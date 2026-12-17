// Package service owns the Pi processes. Clients never open Pi session files.
package service

import (
	"bufio"
	"bytes"
	"crypto/rand"
	"crypto/sha256"
	_ "embed"
	"encoding/json"
	"errors"
	"fmt"
	"net"
	"os"
	"os/exec"
	"path/filepath"
	"slices"
	"strings"
	"sync"
	"time"

	"remote-pi/internal/control"
	"remote-pi/internal/history"
	"remote-pi/internal/terminal"
	"remote-pi/internal/wire"
)

//go:embed bridge.ts
var extension []byte

type Hub struct {
	mu       sync.Mutex
	live     map[string]*session
	roots    []string
	bridge   string
	lock     *os.File
	command  func(...string) *exec.Cmd
	closed   bool
	children sync.WaitGroup
}

type session struct {
	info              wire.Session
	proc              *terminal.Process
	path, claim, task string
	ready, switching  bool
	gate              control.Gate
	epoch             uint64
	owner             *peer
	viewers           map[*peer]bool
	screen            []byte
	options           *wire.Options
	commands          []wire.Command
	messages          []wire.Message
	tools             []wire.Message
	panels            []wire.Message
	delta             strings.Builder
	dialog            *wire.Dialog
	answered          string
}

type peer struct {
	pending  map[string]uint64
	local    bool
	watching *session
	lease    *control.Lease
	out      chan wire.Frame
	conn     net.Conn
}

func New(dir string, lock *os.File, roots []string) (*Hub, error) {
	path := filepath.Join(dir, "bridge.ts")
	if err := os.WriteFile(path, extension, 0600); err != nil {
		return nil, err
	}
	return &Hub{live: make(map[string]*session), roots: roots, bridge: path, lock: lock, command: func(args ...string) *exec.Cmd { return exec.Command("pi", args...) }}, nil
}

func (h *Hub) Close() {
	h.mu.Lock()
	h.closed = true
	for _, s := range h.live {
		s.proc.Stop()
	}
	h.mu.Unlock()
	h.children.Wait()
}

// Never block the Pi reader on a slow client. Reconnect to get a fresh snapshot.
func (p *peer) send(frame wire.Frame) {
	select {
	case p.out <- frame:
	default:
		p.conn.Close()
	}
}

func (h *Hub) Serve(conn net.Conn, local bool) {
	p := &peer{conn: conn, local: local, out: make(chan wire.Frame, 128)}
	defer func() {
		conn.Close()
		h.mu.Lock()
		p.detach()
		close(p.out)
		h.mu.Unlock()
	}()
	go func() {
		enc := json.NewEncoder(conn)
		for frame := range p.out {
			conn.SetWriteDeadline(time.Now().Add(15 * time.Second))
			if err := enc.Encode(frame); err != nil {
				conn.Close()
				return
			}
		}
	}()
	lines := bufio.NewScanner(conn)
	lines.Buffer(nil, wire.MaxRequest)
	var last uint64
	for lines.Scan() {
		var r wire.Request
		if json.Unmarshal(lines.Bytes(), &r) != nil || r.ID <= last {
			return
		}
		last = r.ID
		err := r.Validate(local)
		if err == nil {
			err = h.handle(p, r)
		}
		if err != nil {
			p.send(wire.Frame{Type: "error", ID: r.ID, Error: err.Error()})
		}
	}
}

func (p *peer) detach() {
	if s := p.watching; s != nil {
		delete(s.viewers, p)
		p.pending = nil
		if s.owner == p {
			s.grant(nil)
		}
		p.watching = nil
	}
}

func (s *session) grant(next *peer) {
	if s.owner != nil {
		s.owner.lease.Release()
		s.owner.lease = nil
	}
	s.owner = next
	s.epoch++
	s.info.Owner = ""
	if next != nil {
		next.lease = s.gate.Take()
		s.info.Owner = "phone"
		if next.local {
			s.info.Owner = "pc"
		}
	}
	for p := range s.viewers {
		p.send(s.frame(p, "control"))
	}
}

func (s *session) frame(p *peer, kind string) wire.Frame {
	info := s.info
	return wire.Frame{Type: kind, Session: &info, Epoch: s.epoch, Control: s.owner == p, Ready: s.ready && !s.switching}
}

func (h *Hub) related(s *session) []wire.Session {
	var links []wire.Session
	for _, other := range h.live {
		if other.info.Parent == s.info.ID || other.info.ID == s.info.Parent {
			links = append(links, other.info)
		}
	}
	slices.SortFunc(links, func(a, b wire.Session) int { return strings.Compare(a.ID, b.ID) })
	return links
}

func (h *Hub) notifyFamily(s *session) {
	for _, info := range h.related(s) {
		h.sendFamily(h.live[info.ID])
	}
}

func (h *Hub) sendFamily(other *session) {
	for p := range other.viewers {
		if !p.local {
			frame := other.frame(p, "related")
			frame.Sessions = h.related(other)
			p.send(frame)
		}
	}
}

func (h *Hub) snapshot(s *session, p *peer, id uint64) {
	f := s.frame(p, "snapshot")
	f.ID = id
	if p.local {
		f.Data = bytes.Clone(s.screen)
	} else {
		f.Options = s.options
		f.Commands = s.commands
		f.Sessions = h.related(s)
		f.Messages = slices.Clone(s.messages)
		f.Tools = s.tools
		f.Panels = s.panels
		f.Delta = s.delta.String()
		f.Dialog = s.dialog
	}
	p.send(f)
	if p.local && s.ready {
		if err := s.write(action{Op: "redraw", PiID: s.info.PiID}); err != nil {
			p.send(wire.Frame{Type: "error", Error: "Pi cannot redraw this session"})
		}
	}
}

// A replaced file must not satisfy a resume request for the old conversation.
func savedID(item history.Saved) string {
	return fmt.Sprintf("saved-%x", sha256.Sum256([]byte(item.ID+"\x00"+item.Path)))
}

func (h *Hub) handle(p *peer, r wire.Request) error {
	var saved []history.Saved
	if r.Op == wire.List || r.Op == wire.Resume {
		var err error
		saved, err = history.List(h.roots...)
		if err != nil {
			return err
		}
	}
	h.mu.Lock()
	defer h.mu.Unlock()
	if h.closed {
		return net.ErrClosed
	}
	switch r.Op {
	case wire.List:
		list := make([]wire.Session, 0, len(h.live)+len(saved))
		for _, s := range h.live {
			list = append(list, s.info)
		}
		for _, item := range saved {
			if h.conflict(nil, item.Path, item.ID) {
				continue
			}
			list = append(list, wire.Session{ID: savedID(item), ResumeBlocked: reservedHistory(item.Path), PiID: item.ID, CWD: item.CWD, Name: item.Name, Updated: item.Updated})
		}
		slices.SortFunc(list, func(a, b wire.Session) int { return strings.Compare(a.ID, b.ID) })
		slices.SortStableFunc(list, func(a, b wire.Session) int {
			if a.Live != b.Live {
				if a.Live {
					return -1
				}
				return 1
			}
			if a.Updated > b.Updated {
				return -1
			}
			if a.Updated < b.Updated {
				return 1
			}
			return 0
		})
		p.send(wire.Frame{Type: "sessions", ID: r.ID, Sessions: list})
		return nil
	case wire.Start, wire.Resume, wire.Watch:
		s := h.live[r.Session]
		if r.Op != wire.Watch {
			item := history.Saved{CWD: r.CWD}
			if r.Op == wire.Resume {
				i := slices.IndexFunc(saved, func(v history.Saved) bool { return savedID(v) == r.Session })
				if i < 0 {
					return errors.New("saved session not found")
				}
				item = saved[i]
			}
			var err error
			s, err = h.launch(item, nil, "")
			if err != nil {
				return err
			}
		}
		if s == nil || r.Op == wire.Watch && r.PiID != "" && (s.switching || r.PiID != s.info.PiID) {
			return errors.New("live session not found")
		}
		p.detach()
		if r.Op != wire.Watch {
			s.grant(p)
		}
		p.watching = s
		s.viewers[p] = true
		h.snapshot(s, p, r.ID)
		return nil
	}
	s := p.watching
	if s == nil || s.switching || r.Session != s.info.ID || r.Epoch != s.epoch {
		return control.ErrReadOnly
	}
	if r.Op == wire.Details {
		if !s.ready {
			return errors.New("Pi is not ready")
		}
		return s.write(action{Op: "details", PiID: s.info.PiID})
	}
	if r.Op == wire.Take {
		s.grant(p)
		return nil
	}
	if s.owner != p {
		return control.ErrReadOnly
	}
	if r.Op == wire.Release {
		s.grant(nil)
		return nil
	}
	ack := wire.Frame{Type: "ack", ID: r.ID}
	deferred := false
	err := p.lease.Dispatch(func() error {
		switch r.Op {
		case wire.Keys:
			return s.proc.WriteInput(r.Data)
		case wire.Resize:
			return s.proc.Resize(r.Cols, r.Rows)
		case wire.Answer, wire.CancelDialog:
			d := s.dialog
			if d == nil || !d.Remote || r.Dialog != d.ID || s.answered == d.ID || (d.Deadline > 0 && time.Now().UnixMilli() >= d.Deadline) {
				return errors.New("question not available")
			}
			if r.Op == wire.Answer {
				switch d.Kind {
				case "confirm":
					if r.Text != "yes" && r.Text != "no" {
						return errors.New("choose yes or no")
					}
				case "select":
					if !slices.Contains(d.Choices, r.Text) {
						return errors.New("unknown choice")
					}
				case "editor":
					if strings.ContainsRune(r.Text, 0) {
						return errors.New("invalid editor text")
					}
				case "input":
					if strings.ContainsAny(r.Text, "\r\n\x00") {
						return errors.New("enter one line")
					}
				default:
					return errors.New("answer this question on the PC")
				}
			}
			if err := s.write(action{Op: string(r.Op), PiID: s.info.PiID, Ticket: d.ID, Text: r.Text}); err != nil {
				return err
			}
			s.answered = d.ID
			return nil
		case wire.Clone, wire.Reload, wire.Stop, wire.Compact, wire.Button, wire.Model, wire.Thinking, wire.Prompt, wire.Steer, wire.Queue, wire.Abort, wire.Rename, wire.ForkPoints, wire.Fork, wire.Navigate, wire.Child:
			if !s.ready {
				return errors.New("Pi is not ready")
			}
			if s.info.Compacting && r.Op != wire.Abort {
				return errors.New("wait for compaction")
			}
			if (r.Op == wire.Clone || r.Op == wire.Reload || r.Op == wire.Compact || r.Op == wire.Stop) && s.info.Busy {
				return errors.New("wait for Pi to become idle")
			}
			if r.Op == wire.Button && (s.info.Busy || !slices.ContainsFunc(s.commands, func(c wire.Command) bool {
				return c.Name == r.Text && c.Source == "extension" && c.Button != ""
			})) {
				return errors.New("extension action unavailable")
			}
			if r.Op == wire.Model || r.Op == wire.Thinking {
				if s.options == nil || s.info.Busy {
					return errors.New("model controls unavailable")
				}
				values := s.options.Models
				if r.Op == wire.Thinking {
					values = s.options.Levels
				}
				if !slices.Contains(values, r.Text) {
					return errors.New("unknown model or thinking level")
				}
			}
			if (r.Op == wire.Navigate || r.Op == wire.Fork || r.Op == wire.ForkPoints) && s.info.Busy {
				return errors.New("Pi is busy. Wait for the reply.")
			}
			if (r.Op == wire.Steer || r.Op == wire.Queue) && !s.info.Busy {
				return errors.New("Pi is idle. Send a new prompt.")
			}
			if s.dialog != nil && r.Op != wire.Abort {
				return errors.New("answer the open question first")
			}
			isInput := r.Op == wire.Prompt || r.Op == wire.Steer || r.Op == wire.Queue || r.Op == wire.Child
			if isInput && strings.HasPrefix(strings.TrimSpace(r.Text), "!") {
				return errors.New("shell command unavailable here. Use Pi on the PC")
			}
			if isInput && strings.HasPrefix(strings.TrimSpace(r.Text), "/") {
				token, _, _ := strings.Cut(r.Text, " ")
				if r.Op != wire.Prompt || s.info.Busy || !slices.ContainsFunc(s.commands, func(c wire.Command) bool { return token == "/"+c.Name }) {
					return errors.New("command unavailable here. Type / in an idle session to list commands")
				}
			}
			if r.Op == wire.Child {
				ack.Receipt = "launched"
				_, err := h.launch(history.Saved{CWD: s.info.CWD}, s, r.Text)
				return err
			}
			a := action{Op: string(r.Op), PiID: s.info.PiID, Text: r.Text, Image: r.Image}
			if !isInput {
				return s.write(a)
			}
			// The bridge can reject input after a successful write.
			if len(p.pending) >= cap(p.out) {
				p.conn.Close()
				return net.ErrClosed
			}
			a.Ticket, a.ViewID = rand.Text(), s.info.ViewID
			if err := s.write(a); err != nil {
				ack.Type, ack.Receipt, ack.Error = "error", "unknown", err.Error()
				return nil
			}
			if p.pending == nil {
				p.pending = make(map[string]uint64)
			}
			p.pending[a.Ticket] = r.ID
			deferred = true
			return nil
		}
		return errors.New("invalid action")
	})
	if err == nil && !deferred && r.Op != wire.Keys && r.Op != wire.Resize {
		p.send(ack)
	}
	return err
}

func (h *Hub) conflict(self *session, path, id string) bool {
	for _, s := range h.live {
		if s != self && (path != "" && (path == s.path || path == s.claim) || id != "" && s.info.PiID == id) {
			return true
		}
	}
	return false
}

// Reserve known pi-subagents storage layouts. A path cannot prove a family link or an idle writer.
func reservedHistory(path string) bool {
	dir := filepath.Dir(path)
	index, run := strings.CutPrefix(filepath.Base(dir), "run-")
	return filepath.Base(path) == "session.jsonl" && run && index != "" && strings.Trim(index, "0123456789") == "" ||
		filepath.Base(filepath.Dir(dir)) == "forks"
}

func (h *Hub) launch(item history.Saved, parent *session, task string) (*session, error) {
	if parent != nil && (!parent.ready || parent.switching || parent.info.PiID == "") {
		return nil, errors.New("parent session unavailable")
	}
	if reservedHistory(item.Path) {
		return nil, errors.New("Pi can still own this history. Inspect it on the PC")
	}
	if !filepath.IsAbs(item.CWD) {
		return nil, errors.New("project path must be absolute")
	}
	info, err := os.Stat(item.CWD)
	if err != nil || !info.IsDir() {
		return nil, errors.New("project directory unavailable")
	}
	if h.conflict(nil, item.Path, item.ID) {
		return nil, errors.New("session already open")
	}
	args := []string{"--extension", h.bridge}
	if item.Path != "" {
		args = append(args, "--session", item.Path)
	}
	cmd := h.command(args...)
	cmd.Dir = item.CWD
	proc, err := terminal.Start(cmd, h.lock)
	if err != nil {
		return nil, err
	}
	s := &session{proc: proc, path: item.Path, task: task, viewers: make(map[*peer]bool), info: wire.Session{ID: rand.Text(), PiID: item.ID, CWD: item.CWD, Name: item.Name, Updated: time.Now().UnixMilli(), Live: true}}
	h.live[s.info.ID] = s
	if parent != nil {
		s.info.Parent, s.info.ParentPiID = parent.info.ID, parent.info.PiID
		h.notifyFamily(s)
	}
	h.children.Add(1)
	go h.run(s)
	return s, nil
}
