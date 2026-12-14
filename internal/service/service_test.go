package service

import (
	"encoding/json"
	"io"
	"net"
	"os"
	"path/filepath"
	"testing"
	"time"

	"remote-pi/internal/control"
	"remote-pi/internal/wire"
)

type testClient struct {
	t    *testing.T
	conn net.Conn
	enc  *json.Encoder
	dec  *json.Decoder
	id   uint64
}

func connect(t *testing.T, h *Hub, local bool) *testClient {
	a, b := net.Pipe()
	t.Cleanup(func() { a.Close() })
	go h.Serve(b, local)
	return &testClient{t: t, conn: a, enc: json.NewEncoder(a), dec: json.NewDecoder(a)}
}

func (c *testClient) send(r wire.Request) {
	c.t.Helper()
	c.id++
	r.ID = c.id
	r.Version = wire.Version
	c.conn.SetWriteDeadline(time.Now().Add(3 * time.Second))
	if err := c.enc.Encode(r); err != nil {
		c.t.Fatal(err)
	}
}

func (c *testClient) wait(kind string) wire.Frame {
	c.t.Helper()
	c.conn.SetReadDeadline(time.Now().Add(8 * time.Second))
	var last string
	for {
		var f wire.Frame
		if err := c.dec.Decode(&f); err != nil {
			c.t.Fatalf("want %s after %q: %v", kind, last, err)
		}
		if f.Type == kind {
			return f
		}
		if f.Error != "" || f.Type == "exit" {
			c.t.Fatalf("want %s, got %s: %s", kind, f.Type, f.Error)
		}
		if f.Type == "terminal" {
			last = string(f.Data)
		} else {
			last = f.Type
		}
	}
}

func TestOwnership(t *testing.T) {
	s := &session{info: wire.Session{ID: "one", Live: true}, viewers: make(map[*peer]bool)}
	h := &Hub{live: map[string]*session{"one": s}}
	pc, phone := connect(t, h, true), connect(t, h, false)
	watch := wire.Request{Op: wire.Watch, Session: "one"}
	for _, c := range []*testClient{pc, phone} {
		c.send(watch)
		if c.wait("snapshot").Control {
			t.Fatal("watch took control")
		}
	}
	take := wire.Request{Op: wire.Take, Session: "one"}
	pc.send(take)
	first := pc.wait("control")
	if !first.Control || phone.wait("control").Control {
		t.Fatal("wrong initial owner")
	}
	phone.send(take)
	phone.wait("error")
	take.Epoch = first.Epoch
	phone.send(take)
	second := phone.wait("control")
	if !second.Control || pc.wait("control").Control {
		t.Fatal("takeover failed")
	}
	for _, r := range []wire.Request{{Op: wire.Prompt, Text: "stale"}, {Op: wire.Queue, Text: "late"}, {Op: wire.Answer, Text: "yes", Dialog: "id"}, {Op: wire.Abort}, {Op: wire.Stop}, {Op: wire.Keys, Data: []byte("x")}} {
		r.Session = "one"
		r.Epoch = second.Epoch
		pc.send(r)
		if pc.wait("error").Error != control.ErrReadOnly.Error() {
			t.Fatalf("accepted %s", r.Op)
		}
	}
	phone.conn.Close()
	released := pc.wait("control")
	if released.Control || released.Session.Owner != "" {
		t.Fatal("disconnect must not transfer ownership")
	}
	take.Epoch = released.Epoch
	pc.send(take)
	if !pc.wait("control").Control {
		t.Fatal("takeover failed")
	}
	pc.send(wire.Request{Op: wire.Abort, Session: "one", Epoch: first.Epoch})
	pc.wait("error")
}

func TestReplacedSession(t *testing.T) {
	dir := t.TempDir()
	path := filepath.Join(dir, "saved.jsonl")
	save := func(id string) {
		data, err := json.Marshal(map[string]string{"type": "session", "id": id, "cwd": dir})
		if err != nil {
			t.Fatal(err)
		}
		if err := os.WriteFile(path, data, 0600); err != nil {
			t.Fatal(err)
		}
	}
	save("first")
	c := connect(t, &Hub{roots: []string{dir}}, false)
	c.send(wire.Request{Op: wire.List})
	old := c.wait("sessions").Sessions[0]
	save("second")
	c.send(wire.Request{Op: wire.Resume, Session: old.ID})
	if c.wait("error").Error != "saved session not found" {
		t.Fatal("resumed a different conversation")
	}
}

func TestSlowSubscriber(t *testing.T) {
	a, b := net.Pipe()
	defer a.Close()
	defer b.Close()
	p := peer{conn: a, out: make(chan wire.Frame, 1)}
	p.send(wire.Frame{Type: "busy"})
	p.send(wire.Frame{Type: "idle"})
	b.SetReadDeadline(time.Now().Add(time.Second))
	if _, err := b.Read(make([]byte, 1)); err != io.EOF {
		t.Fatalf("want closed connection: %v", err)
	}
}
