//go:build integration

package main

import (
	"bytes"
	"context"
	"encoding/json"
	"os"
	"os/exec"
	"path/filepath"
	"testing"
	"time"

	"github.com/creack/pty"
	"remote-pi/internal/wire"
)

func TestLaptopAttach(t *testing.T) {
	if os.Getenv("REMOTE_PI_TEST_CLIENT") == "1" {
		if err := run([]string{"new"}); err != nil {
			t.Fatal(err)
		}
		return
	}
	dir := t.TempDir()
	project := t.TempDir()
	t.Setenv("HOME", dir)
	t.Setenv("PI_OFFLINE", "1")
	t.Setenv("PI_CODING_AGENT_DIR", filepath.Join(dir, "agent"))
	t.Setenv("XDG_RUNTIME_DIR", dir)
	runtime := filepath.Join(dir, "remote-pi")
	if err := os.Mkdir(runtime, 0700); err != nil {
		t.Fatal(err)
	}
	ctx, cancel := context.WithTimeout(t.Context(), 15*time.Second)
	path := filepath.Join(runtime, "control.sock")
	done := make(chan error, 1)
	go func() { done <- serve(ctx, runtime, path, nil, "") }()
	defer func() {
		cancel()
		if err := <-done; err != nil {
			t.Error(err)
		}
	}()
	viewer := dial(t, ctx, path)
	defer viewer.Close()
	deadline, _ := ctx.Deadline()
	viewer.SetDeadline(deadline)
	cmd := exec.CommandContext(ctx, os.Args[0], "-test.run=^TestLaptopAttach$")
	cmd.Dir = project
	cmd.Env = append(os.Environ(), "REMOTE_PI_TEST_CLIENT=1", "TERM=xterm-256color")
	tty, err := pty.StartWithSize(cmd, &pty.Winsize{Cols: 100, Rows: 30})
	if err != nil {
		t.Fatal(err)
	}
	defer tty.Close()
	defer func() { cmd.Process.Kill(); cmd.Wait() }()
	see := func(needle string) {
		t.Helper()
		var screen bytes.Buffer
		buf := make([]byte, 8192)
		for !bytes.Contains(screen.Bytes(), []byte(needle)) {
			n, err := tty.Read(buf)
			screen.Write(buf[:n])
			if err != nil {
				t.Fatalf("missing %q: %v %.500q", needle, err, screen.String())
			}
		}
	}
	see("Control granted")
	in, out := json.NewDecoder(viewer), json.NewEncoder(viewer)
	var id uint64
	send := func(op wire.Op, session string, epoch uint64) {
		id++
		if err := out.Encode(wire.Request{Version: 1, ID: id, Op: op, Session: session, Epoch: epoch}); err != nil {
			t.Fatal(err)
		}
	}
	read := func(kind string) wire.Frame {
		t.Helper()
		for {
			var f wire.Frame
			if err := in.Decode(&f); err != nil {
				t.Fatal(err)
			}
			if f.Type == kind {
				return f
			}
			if f.Error != "" || f.Type == "exit" {
				t.Fatalf("unexpected %s: %s", f.Type, f.Error)
			}
		}
	}
	send(wire.List, "", 0)
	sessions := read("sessions").Sessions
	if len(sessions) != 1 || sessions[0].CWD != project {
		t.Fatal("missing laptop session")
	}
	sid := sessions[0].ID
	send(wire.Watch, sid, 0)
	current := read("snapshot")
	for current.Session.PiID == "" {
		current = read("control")
	}
	send(wire.Take, sid, current.Epoch)
	if !read("control").Control {
		t.Fatal("takeover failed")
	}
	see("Read-only")
	if _, err := tty.WriteString("/quit\r\x1dt"); err != nil {
		t.Fatal(err)
	}
	see("Control granted")
	if read("control").Control {
		t.Fatal("old owner retained control")
	}
	if _, err := tty.WriteString("/name Laptop\r"); err != nil {
		t.Fatal(err)
	}
	send(wire.Release, sid, 0)
	read("error")
	if _, err := tty.WriteString("\x1dd"); err != nil {
		t.Fatal(err)
	}
	if read("control").Session.Owner != "" {
		t.Fatal("client did not detach")
	}
	send(wire.List, "", 0)
	if entries := read("sessions").Sessions; len(entries) != 1 || entries[0].ID != sid {
		t.Fatal("detaching stopped Pi")
	}
}
