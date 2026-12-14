package main

import (
	"context"
	"encoding/json"
	"errors"
	"net"
	"os"
	"path/filepath"
	"syscall"
	"testing"
	"time"

	"remote-pi/internal/wire"
)

func TestServiceRestart(t *testing.T) {
	dir := t.TempDir()
	path := filepath.Join(dir, "control.sock")
	roots := []string{t.TempDir()}
	for range 2 {
		ctx, cancel := context.WithTimeout(t.Context(), 5*time.Second)
		done := make(chan error, 1)
		go func() { done <- serve(ctx, dir, path, roots, "") }()
		c := dial(t, ctx, path)
		if err := serve(ctx, dir, path, roots, ""); !errors.Is(err, syscall.EWOULDBLOCK) {
			cancel()
			t.Fatalf("second service: %v", err)
		}
		if err := json.NewEncoder(c).Encode(wire.Request{Op: wire.List, ID: 1, Version: 1}); err != nil {
			cancel()
			t.Fatal(err)
		}
		var f wire.Frame
		if err := json.NewDecoder(c).Decode(&f); err != nil || f.Type != "sessions" {
			cancel()
			t.Fatalf("inventory: %v %v", f, err)
		}
		c.Close()
		cancel()
		if err := <-done; err != nil {
			t.Fatal(err)
		}
	}
}

func dial(t *testing.T, ctx context.Context, path string) net.Conn {
	t.Helper()
	for {
		c, err := net.Dial("unix", path)
		if err == nil {
			c.SetDeadline(time.Now().Add(2 * time.Second))
			return c
		}
		select {
		case <-ctx.Done():
			t.Fatal(err)
		case <-time.After(10 * time.Millisecond):
		}
	}
}

func TestRejectUnsafeRuntime(t *testing.T) {
	root := t.TempDir()
	t.Setenv("XDG_RUNTIME_DIR", root)
	if err := os.Symlink(t.TempDir(), filepath.Join(root, "remote-pi")); err != nil {
		t.Fatal(err)
	}
	if err := run([]string{"list"}); err == nil || err.Error() != "unsafe runtime directory" {
		t.Fatal(err)
	}
}
