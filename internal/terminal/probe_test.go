//go:build linux && integration

package terminal

import (
	"bufio"
	"bytes"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/http/httptest"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/creack/pty"
	"remote-pi/internal/control"
)

type event struct{ Kind, Value string }

type probe struct {
	t       *testing.T
	gate    control.Gate
	input   io.Writer
	events  chan event
	id      string
	mu      sync.Mutex
	output  bytes.Buffer
	changed chan struct{}
}

func (p *probe) Write(data []byte) (int, error) {
	p.mu.Lock()
	defer p.mu.Unlock()
	n, err := p.output.Write(data)
	select {
	case p.changed <- struct{}{}:
	default:
	}
	return n, err
}

func (p *probe) screen() string {
	p.mu.Lock()
	defer p.mu.Unlock()
	return p.output.String()
}

func (p *probe) visible(text string) {
	p.t.Helper()
	timeout := time.After(8 * time.Second)
	for !strings.Contains(p.screen(), text) {
		select {
		case <-p.changed:
		case <-timeout:
			p.t.Fatalf("missing %q: %.2000q", text, p.screen())
		}
	}
}

func (p *probe) next(kind string) string {
	p.t.Helper()
	select {
	case e, ok := <-p.events:
		if !ok || e.Kind != kind {
			p.t.Fatalf("want %s, got %+v: %.1800q", kind, e, p.screen())
		}
		return e.Value
	case <-time.After(10 * time.Second):
		p.t.Fatalf("no %s: %.1800q", kind, p.screen())
	}
	return ""
}

func (p *probe) expect(kind, value string) {
	p.t.Helper()
	if got := p.next(kind); got != value {
		p.t.Fatalf("%s: got %q, want %q", kind, got, value)
	}
}

func (p *probe) send(lease *control.Lease, input string, want error) {
	p.t.Helper()
	err := lease.Dispatch(func() error { _, err := io.WriteString(p.input, input); return err })
	if err != want {
		p.t.Fatalf("input %q: got %v, want %v", input, err, want)
	}
}

func startPi(t *testing.T, url string, rpc bool) *probe {
	t.Helper()
	dir := t.TempDir()
	config := fmt.Sprintf(`{"providers":{"fixture":{"baseUrl":%q,"api":"openai-completions","apiKey":"fixture","models":[{"id":"fake"}]}}}`, url+"/v1")
	if err := os.WriteFile(filepath.Join(dir, "models.json"), []byte(config), 0600); err != nil {
		t.Fatal(err)
	}
	bridge, err := filepath.Abs("testdata/probe.ts")
	if err != nil {
		t.Fatal(err)
	}
	args := []string{"--offline", "--agent-dir", dir, "--no-approve", "--no-context-files", "--no-extensions", "--no-tools", "--no-session", "-e", bridge, "--provider", "fixture", "--model", "fake"}
	if rpc {
		args = append(args, "--mode", "rpc")
	}
	cmd := exec.Command("pi", args...)
	cmd.Dir = dir
	cmd.Env = []string{"HOME=" + dir, "PATH=" + os.Getenv("PATH"), "TERM=xterm-256color", "LANG=C.UTF-8"}
	read, write, err := os.Pipe()
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { read.Close() })
	cmd.ExtraFiles = []*os.File{write}
	p := &probe{t: t, events: make(chan event, 32), changed: make(chan struct{}, 1)}
	if rpc {
		cmd.Stdout = p
		cmd.Stderr = p
		p.input, err = cmd.StdinPipe()
		if err == nil {
			err = cmd.Start()
		}
	} else {
		var tty *os.File
		tty, err = pty.StartWithSize(cmd, &pty.Winsize{Rows: 40, Cols: 120})
		if err == nil {
			p.input = tty
			t.Cleanup(func() { tty.Close() })
			go io.Copy(p, tty)
		}
	}
	write.Close()
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { cmd.Process.Kill(); cmd.Wait() })
	go func() {
		defer close(p.events)
		lines := bufio.NewScanner(read)
		for lines.Scan() {
			var e event
			if json.Unmarshal(lines.Bytes(), &e) != nil {
				return
			}
			select {
			case p.events <- e:
			case <-t.Context().Done():
				return
			}
		}
	}()
	p.id = p.next("session")
	if p.id == "" {
		t.Fatal("no session id")
	}
	if !rpc {
		p.visible("probe-ready")
	}
	return p
}

func fixture(t *testing.T) (string, chan struct{}) {
	resume := make(chan struct{}, 1)
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "text/event-stream")
		fmt.Fprint(w, "data: {\"choices\":[{\"index\":0,\"delta\":{\"role\":\"assistant\",\"content\":\"first\"}}]}\n\n")
		w.(http.Flusher).Flush()
		select {
		case <-resume:
		case <-r.Context().Done():
			return
		case <-t.Context().Done():
			return
		}
		fmt.Fprint(w, "data: {\"choices\":[{\"index\":0,\"delta\":{\"content\":\"second\"},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n")
	}))
	t.Cleanup(server.Close)
	return server.URL, resume
}

func TestTerminalHandoff(t *testing.T) {
	url, resume := fixture(t)
	p := startPi(t, url, false)
	pc := p.gate.Take()
	p.send(pc, "hello\r", nil)
	p.expect("delta", "first")
	phone := p.gate.Take()
	for _, input := range []string{"\x03", "\x1b", "\x10", "\x1b[200~bad\x1b[201~\r", "/quit\r"} {
		p.send(pc, input, control.ErrReadOnly)
	}
	resume <- struct{}{}
	p.expect("delta", "second")
	p.expect("settled", "false")
	p.send(phone, "/probe-confirm\r", nil)
	p.expect("dialog", "confirm")
	p.visible("Probe question")
	back := p.gate.Take()
	p.send(phone, "\x1b", control.ErrReadOnly)
	p.send(pc, "\r", control.ErrReadOnly)
	p.send(back, "\r", nil)
	p.expect("answer", "true")
	p.send(back, "/probe-custom\r", nil)
	p.expect("dialog", "custom")
	p.visible("Probe panel")
	p.send(back, "x", nil)
	p.expect("panel", "closed")
}

func TestManagedChild(t *testing.T) {
	url, resume := fixture(t)
	parent := startPi(t, url, false)
	phone := parent.gate.Take()
	parent.send(phone, "/probe-child separate task\r", nil)
	task := parent.next("spawn")
	if task != "separate task" {
		t.Fatal(task)
	}
	child := startPi(t, url, false)
	if child.id == parent.id {
		t.Fatal("child reused parent session")
	}
	owner := child.gate.Take()
	child.send(owner, task+"\r", nil)
	child.expect("delta", "first")
	parent.send(phone, "/probe-confirm\r", nil)
	parent.expect("dialog", "confirm")
	parent.visible("Probe question")
	parent.send(phone, "\r", nil)
	parent.expect("answer", "true")
	child.send(owner, "\x1b", nil)
	child.expect("settled", "true")
	child.send(owner, "continue\r", nil)
	child.expect("delta", "first")
	resume <- struct{}{}
	child.expect("delta", "second")
	child.expect("settled", "false")
}

func TestRPCComparison(t *testing.T) {
	url, _ := fixture(t)
	p := startPi(t, url, true)
	pc := p.gate.Take()
	p.send(pc, `{"type":"get_commands"}`+"\n", nil)
	p.visible(`"name":"probe-confirm"`)
	if strings.Contains(p.screen(), `"name":"settings"`) {
		t.Fatal("check built-in command support again")
	}
	p.send(pc, `{"type":"prompt","message":"/probe-custom"}`+"\n", nil)
	p.expect("dialog", "custom")
	p.expect("panel", "undefined")
}
