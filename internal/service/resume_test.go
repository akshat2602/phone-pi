//go:build integration

package service

import (
	"fmt"
	"os"
	"path/filepath"
	"testing"

	"remote-pi/internal/wire"
)

func TestResumeBranch(t *testing.T) {
	h, project, _ := fixtureHub(t)
	root := t.TempDir()
	h.roots = append(h.roots, root)
	path := filepath.Join(root, "branch.jsonl")
	const id = "ca4bb3db-9595-4b98-bafb-4e29002eb255"
	data := fmt.Sprintf(`{"type":"session","version":3,"id":%q,"timestamp":"2025-01-01T00:00:00Z","cwd":%q}
{"type":"message","id":"aabbcc01","parentId":null,"timestamp":"2025-01-01T00:00:01Z","message":{"role":"user","content":"base","timestamp":1000}}
{"type":"message","id":"aabbcc02","parentId":"aabbcc01","timestamp":"2025-01-01T00:00:02Z","message":{"role":"user","content":"abandoned","timestamp":2000}}
{"type":"message","id":"aabbcc03","parentId":"aabbcc01","timestamp":"2025-01-01T00:00:03Z","message":{"role":"user","content":"active","timestamp":3000}}
`, id, project)
	if err := os.WriteFile(path, []byte(data), 0600); err != nil {
		t.Fatal(err)
	}
	phone := connect(t, h, false)
	pc := connect(t, h, true)
	phone.send(wire.Request{Op: wire.List})
	list := phone.wait("sessions").Sessions
	if len(list) != 1 || list[0].Live || list[0].PiID != id {
		t.Fatalf("unexpected inventory: %+v", list)
	}
	resume := wire.Request{Op: wire.Resume, Session: list[0].ID}
	phone.send(resume)
	live := phone.wait("snapshot")
	if live.Ready {
		t.Fatal("resume started before Pi was ready")
	}
	pc.send(resume)
	if pc.wait("error").Error != "session already open" {
		t.Fatal("duplicate resume")
	}
	restored := phone.wait("snapshot")
	if !restored.Ready || restored.Session.ID != live.Session.ID || restored.Session.CWD != project || restored.Session.PiID != id {
		t.Fatalf("wrong session: %+v", restored.Session)
	}
	if len(restored.Messages) != 2 || restored.Messages[0].Text != "base" || restored.Messages[1].Text != "active" {
		t.Fatalf("wrong branch: %+v", restored.Messages)
	}
	phone.send(wire.Request{Op: wire.List})
	if sessions := phone.wait("sessions").Sessions; len(sessions) != 1 || !sessions[0].Live {
		t.Fatal("duplicate inventory entry")
	}
	phone.send(wire.Request{Op: wire.Stop, Session: live.Session.ID, Epoch: live.Epoch})
	if exit := phone.wait("exit"); exit.Error != "" || exit.Session.Live {
		t.Fatalf("unclean shutdown: %s", exit.Error)
	}
	if _, err := os.Stat(path); err != nil {
		t.Fatal("quit lost the session file")
	}
	if err := os.RemoveAll(project); err != nil {
		t.Fatal(err)
	}
	pc.send(resume)
	if pc.wait("error").Error != "project directory unavailable" {
		t.Fatal("missing project accepted")
	}
}
