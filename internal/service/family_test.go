package service

import (
	"os"
	"path/filepath"
	"testing"

	"remote-pi/internal/wire"
)

func TestFamilyIdentity(t *testing.T) {
	root := &session{info: wire.Session{ID: "root", PiID: "a", Live: true}}
	child := &session{info: wire.Session{ID: "child", PiID: "b", Parent: "root", ParentPiID: "a", Live: true}}
	leaf := &session{info: wire.Session{ID: "leaf", PiID: "c", Parent: "child", ParentPiID: "b", Live: true}}
	h := Hub{live: map[string]*session{"root": root, "child": child, "leaf": leaf}}
	viewer := &peer{out: make(chan wire.Frame, 4)}
	leaf.viewers = map[*peer]bool{viewer: true}
	h.event(child, event{Type: "ready", PiID: "b"})
	if len(viewer.out) != 1 || len((<-viewer.out).Sessions) != 1 {
		t.Fatal("missing family update")
	}
	h.event(child, event{Type: "ready", PiID: "b", BranchChanged: true})
	if len(h.related(child)) != 2 || child.info.ParentPiID != "a" {
		t.Fatal("branch change broke the family")
	}
	h.event(child, event{Type: "ready", PiID: "fork"})
	if len(h.related(child)) != 0 || child.info.ParentPiID != "" || leaf.info.Parent != "" || leaf.info.ParentPiID != "b" {
		t.Fatal("wrong conversation identity after fork")
	}
	if len(viewer.out) != 1 || len((<-viewer.out).Sessions) != 0 {
		t.Fatal("fork inherited a family")
	}
	if h.handle(viewer, wire.Request{Op: wire.Watch, Session: "child", PiID: "b"}) == nil {
		t.Fatal("stale link opened a fork")
	}
}

func TestReservedHistory(t *testing.T) {
	root := t.TempDir()
	h := Hub{roots: []string{root}}
	for _, name := range []string{"parent/run/run-0/session.jsonl", "parent/forks/run/context.jsonl", "clone.jsonl", "run-tests/session.jsonl"} {
		path := filepath.Join(root, name)
		if err := os.MkdirAll(filepath.Dir(path), 0700); err != nil {
			t.Fatal(err)
		}
		data := `{"type":"session","id":"` + name + `","parentSession":"parent.jsonl","cwd":"/"}`
		if err := os.WriteFile(path, []byte(data), 0600); err != nil {
			t.Fatal(err)
		}
	}
	alias := filepath.Join(root, "alias")
	if err := os.Symlink(filepath.Join(root, "parent/run/run-0/session.jsonl"), alias); err != nil {
		t.Fatal(err)
	}
	current := &session{}
	if !h.claim(current, filepath.Join(root, "clone.jsonl")) || h.claim(current, alias) {
		t.Fatal("wrong switch decision")
	}
	phone := connect(t, &h, false)
	phone.send(wire.Request{Op: wire.List})
	rows := phone.wait("sessions").Sessions
	if len(rows) != 4 {
		t.Fatal("history disappeared")
	}
	for _, row := range rows {
		if row.Parent != "" || row.ResumeBlocked != (row.PiID != "clone.jsonl" && row.PiID != "run-tests/session.jsonl") {
			t.Fatal("wrong history classification")
		}
		if row.ResumeBlocked {
			phone.send(wire.Request{Op: wire.Resume, Session: row.ID})
			phone.wait("error")
		}
	}
}
