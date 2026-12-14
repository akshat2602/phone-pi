package client

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"io"
	"net"
	"os"
	"os/exec"
	"reflect"
	"strings"
	"sync/atomic"
	"testing"
	"time"

	"github.com/creack/pty"
	"golang.org/x/sys/unix"

	"remote-pi/internal/wire"
)

const testTimeout = 5 * time.Second

func testPipe(t *testing.T) (net.Conn, net.Conn) {
	t.Helper()
	local, server := net.Pipe()
	t.Cleanup(func() { local.Close(); server.Close() })
	if err := server.SetDeadline(time.Now().Add(testTimeout)); err != nil {
		t.Fatal(err)
	}
	return local, server
}

func testRead(t *testing.T, decoder *json.Decoder) wire.Request {
	t.Helper()
	var request wire.Request
	if err := decoder.Decode(&request); err != nil {
		t.Fatal(err)
	}
	return request
}

func testFrame(t *testing.T, encoder *json.Encoder, frame wire.Frame) {
	t.Helper()
	if err := encoder.Encode(frame); err != nil {
		t.Fatal(err)
	}
}

func testDone(t *testing.T, done <-chan error) error {
	t.Helper()
	select {
	case err := <-done:
		return err
	case <-time.After(testTimeout):
		t.Fatal("client did not stop")
		return nil
	}
}

func TestRunList(t *testing.T) {
	for _, responseID := range []uint64{1, 2} {
		local, server := testPipe(t)
		var out bytes.Buffer
		done := make(chan error, 1)
		go func() {
			done <- run(context.Background(), local, wire.Request{Op: wire.List, ID: 9, Version: 9}, nil, &out, io.Discard)
		}()
		if request := testRead(t, json.NewDecoder(server)); request.Op != wire.List || request.ID != 1 || request.Version != 1 {
			t.Fatalf("list request: %+v", request)
		}
		testFrame(t, json.NewEncoder(server), wire.Frame{Type: "sessions", ID: responseID, Sessions: []wire.Session{
			{ID: "a", Name: "First", CWD: "/work/a", Live: true, Busy: true},
			{ID: "b", Name: "Second\x1b", CWD: "/work/b"},
		}})
		if err := testDone(t, done); (err == nil) != (responseID == 1) {
			t.Fatalf("list response ID %d: %v", responseID, err)
		}
		if responseID == 1 {
			for _, field := range []string{"ID", "NAME", "CWD", "STATUS", `"a"`, "First", "/work/a", "busy", "saved", `Second\x1b`} {
				if !strings.Contains(out.String(), field) {
					t.Errorf("missing %q in %q", field, out.String())
				}
			}
		}
	}
}

type statusEvents chan string

func (events statusEvents) Write(data []byte) (int, error) {
	events <- string(data)
	return len(data), nil
}

func (events statusEvents) expect(t *testing.T, text string) {
	t.Helper()
	select {
	case status := <-events:
		if !strings.Contains(status, text) {
			t.Fatalf("status %q does not contain %q", status, text)
		}
	case <-time.After(testTimeout):
		t.Fatalf("no status with %q", text)
	}
}

func testTTY(t *testing.T) (master, tty *os.File, before unix.Termios) {
	t.Helper()
	master, tty, err := pty.Open()
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { master.Close(); tty.Close() })
	if err := pty.Setsize(tty, &pty.Winsize{Rows: 24, Cols: 80}); err != nil {
		t.Fatal(err)
	}
	return master, tty, ttyMode(t, tty)
}

func ttyMode(t *testing.T, tty *os.File) unix.Termios {
	t.Helper()
	mode, err := unix.IoctlGetTermios(int(tty.Fd()), unix.TCGETS)
	if err != nil {
		t.Fatal(err)
	}
	return *mode
}

func TestRunWatchHandoff(t *testing.T) {
	local, server := testPipe(t)
	master, tty, before := testTTY(t)
	var out bytes.Buffer
	status := make(statusEvents, 8)
	done := make(chan error, 1)
	go func() {
		done <- run(context.Background(), local, wire.Request{Op: wire.Watch, Session: "one"}, tty, &out, status)
	}()
	decoder, encoder := json.NewDecoder(server), json.NewEncoder(server)
	if request := testRead(t, decoder); request.Op != wire.Watch || request.Session != "one" || request.ID != 1 {
		t.Fatalf("watch request: %+v", request)
	}
	session := &wire.Session{ID: "one"}
	testFrame(t, encoder, wire.Frame{Type: "snapshot", Session: session, Epoch: 5, Data: []byte("initial\x1b[0m")})
	status.expect(t, "Read-only. Press Ctrl+] then t")
	if mode := ttyMode(t, tty); mode.Lflag&(unix.ICANON|unix.ECHO|unix.ISIG) != 0 {
		t.Fatalf("terminal is not raw: %+v", mode)
	}
	typeInput := func(text string) {
		t.Helper()
		if _, err := io.WriteString(master, text); err != nil {
			t.Fatal(err)
		}
	}
	expect := func(id uint64, op wire.Op, epoch uint64) wire.Request {
		t.Helper()
		request := testRead(t, decoder)
		if request.ID != id || request.Version != 1 || request.Op != op || request.Session != "one" || request.Epoch != epoch {
			t.Fatalf("expected request %d %s at epoch %d, got %+v", id, op, epoch, request)
		}
		return request
	}
	typeInput("blocked\x1dt")
	expect(2, wire.Take, 5)
	testFrame(t, encoder, wire.Frame{Type: "ack", ID: 2})
	testFrame(t, encoder, wire.Frame{Type: "terminal", Data: []byte("live\r\n")})
	testFrame(t, encoder, wire.Frame{Type: "control", Session: session, Epoch: 6, Control: true})
	status.expect(t, "Control granted")
	if size := expect(3, wire.Resize, 6); size.Rows != 24 || size.Cols != 80 {
		t.Fatalf("initial size: %+v", size)
	}
	typeInput("x\x03\r")
	for got := ""; got != "x\x03\r"; {
		request := testRead(t, decoder)
		got += string(request.Data)
		if request.Op != wire.Keys || request.Session != "one" || request.Epoch != 6 || !strings.HasPrefix("x\x03\r", got) {
			t.Fatalf("raw input: %+v, bytes %q", request, got)
		}
	}
	if err := pty.Setsize(tty, &pty.Winsize{Rows: 30, Cols: 100}); err != nil {
		t.Fatal(err)
	}
	if err := unix.Kill(os.Getpid(), unix.SIGWINCH); err != nil {
		t.Fatal(err)
	}
	size := testRead(t, decoder)
	if size.Op != wire.Resize || size.Session != "one" || size.Epoch != 6 || size.Rows != 30 || size.Cols != 100 {
		t.Fatalf("changed size: %+v", size)
	}
	testFrame(t, encoder, wire.Frame{Type: "control", Session: session, Epoch: 7})
	status.expect(t, "Read-only. Press Ctrl+] then t")
	testFrame(t, encoder, wire.Frame{Type: "error", ID: size.ID, Error: "stale lease"})
	status.expect(t, "stale lease")
	typeInput("blocked again\x1dt")
	expect(size.ID+1, wire.Take, 7)
	testFrame(t, encoder, wire.Frame{Type: "control", Session: session, Epoch: 8, Control: true})
	status.expect(t, "Control granted")
	expect(size.ID+2, wire.Resize, 8)
	typeInput("\x1dd")
	expect(size.ID+3, wire.Release, 8)
	if err := testDone(t, done); err != nil {
		t.Fatal(err)
	}
	if got := out.String(); got != "initial\x1b[0mlive\r\n" {
		t.Fatalf("terminal output: %q", got)
	}
	if after := ttyMode(t, tty); after != before {
		t.Fatalf("terminal did not restore: before %+v, after %+v", before, after)
	}
}

func TestRunStartAndResume(t *testing.T) {
	for _, op := range []wire.Op{wire.Start, wire.Resume} {
		t.Run(string(op), func(t *testing.T) {
			local, server := testPipe(t)
			stdin, input, err := os.Pipe()
			if err != nil {
				t.Fatal(err)
			}
			defer stdin.Close()
			defer input.Close()
			done := make(chan error, 1)
			initial := wire.Request{Op: op, CWD: "/work", Session: "saved"}
			go func() { done <- run(context.Background(), local, initial, stdin, io.Discard, io.Discard) }()
			decoder, encoder := json.NewDecoder(server), json.NewEncoder(server)
			if request := testRead(t, decoder); request.Op != op || request.CWD != initial.CWD || request.Session != initial.Session {
				t.Fatalf("initial request: %+v", request)
			}
			testFrame(t, encoder, wire.Frame{Type: "snapshot", Session: &wire.Session{ID: "live"}, Epoch: 1, Control: true})
			if _, err := io.WriteString(input, "k"); err != nil {
				t.Fatal(err)
			}
			if request := testRead(t, decoder); request.Session != "live" || request.Epoch != 1 || request.Op != wire.Keys || string(request.Data) != "k" {
				t.Fatalf("initial keys: %+v", request)
			}
			testFrame(t, encoder, wire.Frame{Type: "exit"})
			if err := testDone(t, done); err != nil {
				t.Fatal(err)
			}
		})
	}
}

func TestRunRestoresOnDisconnect(t *testing.T) {
	local, server := testPipe(t)
	_, tty, before := testTTY(t)
	status := make(statusEvents, 2)
	done := make(chan error, 1)
	go func() {
		done <- run(context.Background(), local, wire.Request{Op: wire.Watch, Session: "one"}, tty, io.Discard, status)
	}()
	testRead(t, json.NewDecoder(server))
	testFrame(t, json.NewEncoder(server), wire.Frame{Type: "snapshot", Session: &wire.Session{ID: "one"}})
	status.expect(t, "Read-only")
	server.Close()
	if err := testDone(t, done); !errors.Is(err, io.EOF) {
		t.Fatalf("disconnect: %v", err)
	}
	if after := ttyMode(t, tty); after != before {
		t.Fatalf("terminal did not restore: before %+v, after %+v", before, after)
	}
}

func TestRunRestoresOnSignal(t *testing.T) {
	if os.Getenv("REMOTE_PI_TEST_SIGNAL") == "1" {
		file := os.NewFile(3, "client socket")
		conn, err := net.FileConn(file)
		file.Close()
		if err != nil {
			t.Fatal(err)
		}
		if err := Run(conn, wire.Request{Op: wire.Start, CWD: "/work"}); !errors.Is(err, context.Canceled) {
			t.Fatalf("interrupted Run: %v", err)
		}
		return
	}
	_, tty, before := testTTY(t)
	fds, err := unix.Socketpair(unix.AF_UNIX, unix.SOCK_STREAM|unix.SOCK_CLOEXEC, 0)
	if err != nil {
		t.Fatal(err)
	}
	localFile, serverFile := os.NewFile(uintptr(fds[0]), "client"), os.NewFile(uintptr(fds[1]), "server")
	defer localFile.Close()
	server, err := net.FileConn(serverFile)
	serverFile.Close()
	if err != nil {
		t.Fatal(err)
	}
	defer server.Close()
	if err := server.SetDeadline(time.Now().Add(testTimeout)); err != nil {
		t.Fatal(err)
	}
	ctx, cancel := context.WithTimeout(context.Background(), 2*testTimeout)
	defer cancel()
	cmd := exec.CommandContext(ctx, os.Args[0], "-test.run=^TestRunRestoresOnSignal$")
	cmd.Env = append(os.Environ(), "REMOTE_PI_TEST_SIGNAL=1", "GORACE=atexit_sleep_ms=0")
	cmd.ExtraFiles = []*os.File{localFile}
	cmd.Stdin = tty
	var output bytes.Buffer
	cmd.Stdout, cmd.Stderr = &output, &output
	if err := cmd.Start(); err != nil {
		t.Fatal(err)
	}
	done := make(chan error, 1)
	go func() { done <- cmd.Wait() }()
	localFile.Close()
	decoder := json.NewDecoder(server)
	testRead(t, decoder)
	testFrame(t, json.NewEncoder(server), wire.Frame{Type: "snapshot", Session: &wire.Session{ID: "one"}, Control: true, Epoch: 1})
	if request := testRead(t, decoder); request.Op != wire.Resize {
		t.Fatalf("initial resize: %+v", request)
	}
	if err := cmd.Process.Signal(unix.SIGTERM); err != nil {
		t.Fatal(err)
	}
	if err := testDone(t, done); err != nil {
		t.Fatalf("child exit: %v: %s", err, &output)
	}
	if after := ttyMode(t, tty); after != before {
		t.Fatalf("terminal did not restore: before %+v, after %+v", before, after)
	}
}

func TestWriteInputDiscardsStaleBatch(t *testing.T) {
	local, server := testPipe(t)
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()
	first := &lease{"one", 1, true}
	latest := &lease{"one", 3, true}
	var current atomic.Pointer[lease]
	current.Store(latest)
	batches := make(chan inputBatch, 2)
	batches <- inputBatch{data: []byte("stale\x1dd"), lease: first}
	batches <- inputBatch{data: []byte("fresh"), lease: latest}
	done := make(chan error, 1)
	go func() {
		done <- writeInput(ctx, local, json.NewEncoder(local), -1, &current, first, batches, nil, nil)
	}()
	if request := testRead(t, json.NewDecoder(server)); request.Op != wire.Keys || request.Epoch != 3 || request.ID != 2 || string(request.Data) != "fresh" {
		t.Fatalf("fresh input: %+v", request)
	}
	cancel()
	if err := testDone(t, done); !errors.Is(err, context.Canceled) {
		t.Fatal(err)
	}
}

func TestKeyParserPreservesPaste(t *testing.T) {
	var parser keyParser
	var keys []byte
	var actions []wire.Op
	send := func(req wire.Request) error {
		if req.Op == wire.Keys {
			keys = append(keys, req.Data...)
		} else {
			actions = append(actions, req.Op)
		}
		return nil
	}
	for _, data := range []string{"\x1b[20", "0~paste\x1dd\x1dt\x1b[201", "~\x1d", "q\x1d\x1d\x1d", "t\x1d"} {
		if err := parser.write([]byte(data), true, send); err != nil {
			t.Fatal(err)
		}
	}
	if err := parser.write([]byte("dunsent"), true, send); !errors.Is(err, errDetached) {
		t.Fatalf("detach result: %v", err)
	}
	if !reflect.DeepEqual(actions, []wire.Op{wire.Take, wire.Release}) || string(keys) != "\x1b[200~paste\x1dd\x1dt\x1b[201~\x1dq\x1d" {
		t.Fatalf("actions %v, keys %q", actions, keys)
	}
}
