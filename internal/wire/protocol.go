// Package wire defines the versioned JSON messages for local and paired clients.
package wire

import (
	"bytes"
	"errors"
	"image"
	_ "image/jpeg"
	_ "image/png"
	"strings"
	"unicode"
	"unicode/utf8"
)

const Version = 1
const MaxRequest = 8 << 20

type Op string

const (
	Clone        Op = "clone"
	Reload       Op = "reload"
	Compact      Op = "compact"
	Button       Op = "button"
	Details      Op = "details"
	List         Op = "list"
	Start        Op = "start"
	Resume       Op = "resume"
	Watch        Op = "watch"
	Take         Op = "take"
	Release      Op = "release"
	Keys         Op = "keys"
	Resize       Op = "resize"
	Model        Op = "model"
	Thinking     Op = "thinking"
	ForkPoints   Op = "forkPoints"
	Navigate     Op = "navigate"
	Fork         Op = "fork"
	Rename       Op = "rename"
	Child        Op = "child"
	Prompt       Op = "prompt"
	Steer        Op = "steer"
	Queue        Op = "queue"
	Abort        Op = "abort"
	CancelDialog Op = "cancelDialog"
	Answer       Op = "answer"
	Stop         Op = "stop"
)

type Attachment struct {
	MimeType string `json:"mimeType"`
	Data     []byte `json:"data"`
}

// ID increases on each connection. Epoch belongs to the currently watched session.
type Request struct {
	Version int         `json:"version"`
	ID      uint64      `json:"id"`
	Op      Op          `json:"op"`
	Session string      `json:"session,omitempty"`
	PiID    string      `json:"piId,omitempty"`
	CWD     string      `json:"cwd,omitempty"`
	Epoch   uint64      `json:"epoch,omitempty"`
	Data    []byte      `json:"data,omitempty"`
	Cols    uint16      `json:"cols,omitempty"`
	Rows    uint16      `json:"rows,omitempty"`
	Text    string      `json:"text,omitempty"`
	Dialog  string      `json:"dialog,omitempty"`
	Image   *Attachment `json:"image,omitempty"`
}

func (r Request) Validate(local bool) error {
	if r.Version != Version || r.ID == 0 {
		return errors.New("invalid protocol version or request ID")
	}
	if img := r.Image; img != nil {
		if r.Op != Prompt || strings.HasPrefix(strings.TrimSpace(r.Text), "/") || len(img.Data) > 4<<20 {
			return errors.New("attach one image up to 4 MiB to a regular prompt")
		}
		size, format, err := image.DecodeConfig(bytes.NewReader(img.Data))
		if err != nil || (format != "jpeg" && format != "png") || img.MimeType != "image/"+format ||
			size.Width <= 0 || size.Height <= 0 || int64(size.Width)*int64(size.Height) > 16_000_000 {
			return errors.New("use a PNG or JPEG image up to 16 megapixels")
		}
	}
	switch r.Op {
	case List:
		return nil
	case Start:
		if r.CWD != "" {
			return nil
		}
	case Watch, Resume:
		if r.Session != "" {
			return nil
		}
	case Fork, Navigate:
		if r.Text != "" && len(r.Text) <= 128 && strings.IndexFunc(r.Text, unicode.IsControl) < 0 {
			return nil
		}
	case Take, Release, Abort, Stop, ForkPoints, Details, Compact, Clone, Reload:
		return nil
	case Keys:
		if local && len(r.Data) > 0 && len(r.Data) <= 65536 {
			return nil
		}
	case Resize:
		if local && r.Cols > 0 && r.Cols <= 1000 && r.Rows > 0 && r.Rows <= 1000 {
			return nil
		}
	case Button, Model, Thinking:
		if r.Text != "" && len(r.Text) <= 512 && strings.IndexFunc(r.Text, unicode.IsControl) < 0 {
			return nil
		}
	case Rename:
		if strings.TrimSpace(r.Text) != "" && utf8.RuneCountInString(r.Text) <= 120 && strings.IndexFunc(r.Text, unicode.IsControl) < 0 {
			return nil
		}
	case Prompt, Steer, Queue, Child:
		if strings.TrimSpace(r.Text) != "" {
			return nil
		}
	case Answer:
		if r.Dialog != "" && len(r.Text) <= 64<<10 {
			return nil
		}
	case CancelDialog:
		if r.Dialog != "" && r.Text == "" {
			return nil
		}
	}
	return errors.New("invalid or unavailable action")
}

type Session struct {
	ID            string `json:"id"`
	ViewID        string `json:"viewId,omitempty"`
	PiID          string `json:"piId,omitempty"`
	Parent        string `json:"parent,omitempty"`
	ParentPiID    string `json:"parentPiId,omitempty"`
	ResumeBlocked bool   `json:"resumeBlocked,omitempty"`
	CWD           string `json:"cwd"`
	Name          string `json:"name"`
	Live          bool   `json:"live"`
	Busy          bool   `json:"busy"`
	Compacting    bool   `json:"compacting,omitempty"`
	Owner         string `json:"owner,omitempty"`
	Updated       int64  `json:"updated"`
}

type Message struct {
	CallID   string `json:"callId,omitempty"`
	Tool     string `json:"tool,omitempty"`
	Target   string `json:"target,omitempty"`
	Inactive bool   `json:"inactive,omitempty"`
	EntryID  string `json:"entryId,omitempty"`
	Role     string `json:"role"`
	Text     string `json:"text"`
}

type Dialog struct {
	Remote   bool     `json:"remote"`
	Message  string   `json:"message,omitempty"`
	Choices  []string `json:"choices,omitempty"`
	Deadline int64    `json:"deadline,omitempty"`
	ID       string   `json:"id"`
	Kind     string   `json:"kind"`
	Title    string   `json:"title"`
}

// The stream starts with a snapshot. A dropped connection needs a new snapshot.
type Command struct {
	Button string `json:"button,omitempty"`
	Name   string `json:"name"`
	Source string `json:"source"`
}

type Options struct {
	Model    string   `json:"model"`
	Models   []string `json:"models"`
	Thinking string   `json:"thinking"`
	Levels   []string `json:"levels"`
}

type Frame struct {
	Receipt    string    `json:"receipt,omitempty"`
	ResetDelta bool      `json:"resetDelta,omitempty"`
	Options    *Options  `json:"options,omitempty"`
	Commands   []Command `json:"commands,omitempty"`
	Type       string    `json:"type"`
	ID         uint64    `json:"id,omitempty"`
	Error      string    `json:"error,omitempty"`
	Sessions   []Session `json:"sessions,omitempty"`
	Session    *Session  `json:"session,omitempty"`
	Epoch      uint64    `json:"epoch,omitempty"`
	Control    bool      `json:"control"`
	Ready      bool      `json:"ready"`
	Data       []byte    `json:"data,omitempty"`
	Messages   []Message `json:"messages,omitempty"`
	Tools      []Message `json:"tools,omitempty"`
	Panels     []Message `json:"panels,omitempty"`
	Delta      string    `json:"delta,omitempty"`
	Dialog     *Dialog   `json:"dialog,omitempty"`
}
