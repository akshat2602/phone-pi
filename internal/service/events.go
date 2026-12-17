package service

import (
	"bufio"
	"bytes"
	"encoding/json"
	"errors"
	"io"
	"path/filepath"
	"strings"
	"sync"
	"time"

	"remote-pi/internal/history"
	"remote-pi/internal/wire"
)

type event struct {
	Panels                                            []wire.Message
	Type, PiID, ViewID, Path, CWD, Name, Text, Ticket string
	Busy, BranchChanged                               bool
	Options                                           *wire.Options
	Commands                                          []wire.Command
	Messages                                          []wire.Message
	Message                                           wire.Message
	Dialog                                            *wire.Dialog
}

type action struct {
	ViewID string           `json:"viewId,omitempty"`
	Op     string           `json:"op"`
	Image  *wire.Attachment `json:"image,omitempty"`
	PiID   string           `json:"piId,omitempty"`
	Ticket string           `json:"ticket,omitempty"`
	Text   string           `json:"text"`
	Error  string           `json:"error,omitempty"`
}

func (s *session) write(a action) error {
	data, err := json.Marshal(a)
	if err != nil {
		return err
	}
	return s.proc.WriteBridge(append(data, '\n'))
}

func (h *Hub) run(s *session) {
	defer h.children.Done()
	var readers sync.WaitGroup
	readers.Add(2)
	go func() {
		defer readers.Done()
		buf := make([]byte, 32<<10)
		for {
			n, err := s.proc.Terminal.Read(buf)
			if n > 0 {
				h.mu.Lock()
				// The project trust prompt can precede extension startup.
				if !s.ready && len(s.screen)+n <= 256<<10 {
					s.screen = append(s.screen, buf[:n]...)
				}
				frame := wire.Frame{Type: "terminal", Data: bytes.Clone(buf[:n])}
				for p := range s.viewers {
					if p.local {
						p.send(frame)
					}
				}
				h.mu.Unlock()
			}
			if err != nil {
				return
			}
		}
	}()
	go func() {
		defer readers.Done()
		lines := bufio.NewScanner(s.proc.Bridge)
		lines.Buffer(nil, 32<<20)
		for lines.Scan() {
			var e event
			if json.Unmarshal(lines.Bytes(), &e) != nil {
				break
			}
			h.mu.Lock()
			if !h.closed {
				h.event(s, e)
			}
			h.mu.Unlock()
		}
		if err := lines.Err(); err != nil && !errors.Is(err, io.EOF) {
			s.proc.Stop()
		}
	}()
	err := s.proc.Wait(readers.Wait)
	h.mu.Lock()
	defer h.mu.Unlock()
	delete(h.live, s.info.ID)
	h.notifyFamily(s)
	s.info.Live = false
	s.grant(nil)
	for p := range s.viewers {
		f := s.frame(p, "exit")
		if err != nil {
			f.Error = err.Error()
		}
		p.send(f)
		p.pending = nil
		p.watching = nil
	}
}

func (h *Hub) claim(s *session, target string) bool {
	path, err := filepath.EvalSymlinks(target)
	if err != nil || !filepath.IsAbs(path) || reservedHistory(target) || reservedHistory(path) || h.conflict(s, path, "") {
		return false
	}
	s.claim = path
	return true
}

func (h *Hub) event(s *session, e event) {
	f := wire.Frame{Type: e.Type}
	switch e.Type {
	case "receipt":
		for p := range s.viewers {
			if id, ok := p.pending[e.Ticket]; ok {
				delete(p.pending, e.Ticket)
				if e.Text != "" {
					p.send(wire.Frame{Type: "error", ID: id, Receipt: "rejected", Error: e.Text})
				} else {
					p.send(wire.Frame{Type: "ack", ID: id, Receipt: "dispatched"})
				}
				break
			}
		}
		return
	case "ready":
		first := !s.ready
		wrongResume := first && s.info.PiID != "" && s.info.PiID != e.PiID
		if wrongResume || e.PiID == "" || h.conflict(s, e.Path, e.PiID) {
			s.proc.Stop()
			return
		}
		// A fork or switch keeps the process ID but replaces the conversation.
		if s.ready && s.info.PiID != e.PiID {
			links := h.related(s)
			s.info.Parent, s.info.ParentPiID = "", ""
			for _, link := range links {
				other := h.live[link.ID]
				if other.info.Parent == s.info.ID {
					other.info.Parent = ""
				}
				h.sendFamily(other)
			}
		}
		changed := e.BranchChanged || s.switching || s.ready && (s.info.PiID != e.PiID || s.info.ViewID != e.ViewID)
		s.info.PiID, s.info.CWD, s.info.Name, s.info.Busy = e.PiID, e.CWD, e.Name, e.Busy
		s.info.ViewID = e.ViewID
		s.info.Compacting = false
		s.switching = false
		if changed {
			s.grant(s.owner)
		}
		s.ready, s.path, s.claim = true, e.Path, ""
		s.screen = nil
		s.panels = e.Panels
		s.options = e.Options
		s.commands = e.Commands
		s.messages = e.Messages
		s.tools = nil
		s.delta.Reset()
		s.dialog = nil
		for p := range s.viewers {
			if p.local {
				p.send(s.frame(p, "control"))
			} else {
				h.snapshot(s, p, 0)
			}
		}
		if first && s.info.Parent != "" {
			h.notifyFamily(s)
		}
		if s.task != "" {
			if err := s.write(action{Op: "prompt", PiID: s.info.PiID, Text: s.task}); err != nil {
				s.proc.Stop()
			}
			s.task = ""
		}
		return
	case "switch", "claim", "spawn":
		result := action{Op: "result", Ticket: e.Ticket}
		if e.Type == "switch" {
			s.switching = true
		} else if e.Type == "claim" {
			if !h.claim(s, e.Text) {
				result.Error = "session unavailable or already open"
			}
		} else if strings.TrimSpace(e.Text) == "" {
			result.Error = "give the child a task"
		} else {
			child, err := h.launch(history.Saved{CWD: s.info.CWD}, s, e.Text)
			if err != nil {
				result.Error = err.Error()
			} else {
				result.Text = child.info.ID
			}
		}
		if s.write(result) != nil {
			s.proc.Stop()
		}
		return
	case "forkPoints":
		if e.PiID == s.info.PiID && !s.switching && s.owner != nil && !s.owner.local {
			frame := s.frame(s.owner, e.Type)
			frame.Messages = e.Messages
			s.owner.send(frame)
		}
		return
	case "details":
		if !s.ready || s.switching || e.PiID != s.info.PiID {
			return
		}
		f.Messages = e.Messages
	case "panels":
		if !s.ready || s.switching || e.PiID != s.info.PiID {
			return
		}
		s.panels, f.Panels = e.Panels, e.Panels
	case "options":
		if !s.ready || s.switching || e.PiID != s.info.PiID {
			return
		}
		s.options, f.Options = e.Options, e.Options
	case "name":
		s.info.Name = e.Name
		h.notifyFamily(s)
	case "compacting":
		s.info.Busy, s.info.Compacting = true, true
	case "busy":
		s.info.Busy = true
	case "idle":
		s.info.Busy, s.info.Compacting = false, false
		s.tools = nil
	case "tools":
		s.tools = e.Messages
		f.Tools = e.Messages
	case "delta":
		s.delta.WriteString(e.Text)
		f.Delta = e.Text
	case "message":
		if e.Message.Role == "assistant" {
			f.ResetDelta = true
			s.delta.Reset()
		}
		if e.Message.Text != "" {
			s.messages = append(s.messages, e.Message)
			f.Messages = []wire.Message{e.Message}
		}
	case "dialog":
		s.dialog = e.Dialog
		f.Dialog = e.Dialog
	case "dismiss":
		s.dialog = nil
	case "error":
		f.Error = e.Text
	default:
		return
	}
	s.info.Updated = time.Now().UnixMilli()
	for p := range s.viewers {
		if p.local && e.Type != "error" {
			continue
		}
		frame := s.frame(p, f.Type)
		frame.Panels = f.Panels
		frame.Options = f.Options
		frame.Tools = f.Tools
		frame.ResetDelta = f.ResetDelta
		frame.Messages, frame.Delta, frame.Dialog, frame.Error = f.Messages, f.Delta, f.Dialog, f.Error
		p.send(frame)
	}
}
