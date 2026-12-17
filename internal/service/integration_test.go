//go:build integration

package service

import (
	"bytes"
	"encoding/base64"
	"fmt"
	"io"
	"net/http"
	"net/http/httptest"
	"os"
	"os/exec"
	"path/filepath"
	"slices"
	"strings"
	"sync/atomic"
	"testing"
	"time"

	"remote-pi/internal/wire"
)

func fixtureHub(t *testing.T) (*Hub, string, chan struct{}) {
	t.Helper()
	return providerHub(t, nil)
}

func providerHub(t *testing.T, respond func(http.ResponseWriter, *http.Request) bool) (*Hub, string, chan struct{}) {
	t.Helper()
	home, project := t.TempDir(), t.TempDir()
	resume := make(chan struct{}, 1)
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "text/event-stream")
		if respond != nil && respond(w, r) {
			return
		}
		fmt.Fprint(w, `data: {"choices":[{"index":0,"delta":{"role":"assistant","content":"one"}}]}`+"\n\n")
		w.(http.Flusher).Flush()
		select {
		case <-resume:
		case <-r.Context().Done():
			return
		case <-t.Context().Done():
			return
		}
		fmt.Fprint(w, `data: {"choices":[{"index":0,"delta":{"content":"two"},"finish_reason":"stop"}]}`+"\n\ndata: [DONE]\n\n")
	}))
	t.Cleanup(server.Close)
	models := fmt.Sprintf(`{"providers":{"fixture":{"apiKey":"fixture","api":"openai-completions","baseUrl":%q,"models":[{"id":"fake","input":["text","image"]},{"id":"reason","reasoning":true}]}}}`, server.URL+"/v1")
	if err := os.WriteFile(filepath.Join(home, "models.json"), []byte(models), 0600); err != nil {
		t.Fatal(err)
	}
	h, err := New(t.TempDir(), nil, []string{filepath.Join(home, "sessions")})
	if err != nil {
		t.Fatal(err)
	}
	h.command = func(args ...string) *exec.Cmd {
		fixed := []string{"--offline", "--no-extensions", "--no-context-files", "--no-mcp", "--agent-dir", home, "--provider", "fixture", "--model", "fake"}
		cmd := exec.Command("pi", append(fixed, args...)...)
		cmd.Env = []string{"PATH=" + os.Getenv("PATH"), "TERM=xterm-256color", "HOME=" + home, "LANG=C.UTF-8"}
		return cmd
	}
	t.Cleanup(h.Close)
	return h, project, resume
}

func TestPhoneCompaction(t *testing.T) {
	requests := make(chan []byte, 8)
	h, project, resume := providerHub(t, func(_ http.ResponseWriter, r *http.Request) bool {
		data, _ := io.ReadAll(r.Body)
		requests <- data
		return false
	})
	settings := []byte(`{"compaction":{"keepRecentTokens":100}}`)
	if err := os.WriteFile(filepath.Join(filepath.Dir(h.roots[0]), "settings.json"), settings, 0600); err != nil {
		t.Fatal(err)
	}
	phone := connect(t, h, false)
	phone.send(wire.Request{Op: wire.Start, CWD: project})
	phone.wait("snapshot")
	s := phone.wait("snapshot")
	send := func(op wire.Op, text string) {
		phone.send(wire.Request{Op: op, Session: s.Session.ID, Epoch: s.Epoch, Text: text})
	}
	for _, text := range []string{"first", strings.Repeat("second ", 160)} {
		resume <- struct{}{}
		send(wire.Prompt, text)
		phone.wait("idle")
		<-requests
	}
	send(wire.Compact, "")
	if !phone.wait("compacting").Session.Compacting {
		t.Fatal("missing compaction status")
	}
	select {
	case <-requests:
	case <-time.After(4 * time.Second):
		t.Fatal("no summary request", phone.wait("error").Error)
	}
	send(wire.Steer, "blocked")
	phone.wait("error")
	send(wire.Abort, "")
	phone.wait("idle")
	if msg := strings.ToLower(phone.wait("error").Error); !strings.Contains(msg, "cancel") && !strings.Contains(msg, "abort") {
		t.Fatal("missing cancellation", msg)
	}
	resume <- struct{}{}
	send(wire.Compact, "")
	phone.wait("compacting")
	phone.wait("idle")
	<-requests
	if phone.wait("panels").Panels[0].Text != "Session compacted." {
		t.Fatal("missing result")
	}
}

func TestSessionDetails(t *testing.T) {
	h, project, _ := providerHub(t, func(w http.ResponseWriter, _ *http.Request) bool {
		fmt.Fprint(w, `data: {"choices":[{"index":0,"delta":{"role":"assistant","content":"ok"},"finish_reason":"stop"}],"usage":{"prompt_tokens":17,"completion_tokens":3,"total_tokens":20}}`+"\n\ndata: [DONE]\n\n")
		return true
	})
	home := filepath.Dir(h.roots[0])
	settings := []byte(`{"steeringMode":"all","retry":{"enabled":false},"externalEditor":"private-marker","enabledModels":["fixture/fake"]}`)
	if err := os.WriteFile(filepath.Join(home, "settings.json"), settings, 0600); err != nil {
		t.Fatal(err)
	}
	owner := connect(t, h, false)
	owner.send(wire.Request{Op: wire.Start, CWD: project})
	owner.wait("snapshot")
	s := owner.wait("snapshot")
	owner.send(wire.Request{Op: wire.Prompt, Session: s.Session.ID, Epoch: s.Epoch, Text: "hello"})
	owner.wait("idle")
	phone := connect(t, h, false)
	phone.send(wire.Request{Op: wire.Watch, Session: s.Session.ID})
	phone.wait("snapshot")
	phone.send(wire.Request{Op: wire.Details, Session: s.Session.ID, Epoch: s.Epoch})
	f := phone.wait("details")
	if f.Control {
		t.Fatal("details granted control")
	}
	values := map[string]string{}
	for _, m := range f.Messages {
		if strings.Contains(m.Text, "private-marker") {
			t.Fatal("private setting in response")
		}
		values[m.Role] = m.Text
	}
	if values["Messages"] != "1 user · 1 assistant" || values["Steer"] != "all" || values["Automatic retry"] != "Off" || values["Scoped models"] != "fixture/fake" || values["Usage"] != "20 tokens · $0.0000" {
		t.Fatalf("wrong details: %v", values)
	}
}

func TestModelOptions(t *testing.T) {
	body := make(chan []byte, 1)
	h, project, resume := providerHub(t, func(_ http.ResponseWriter, r *http.Request) bool {
		data, _ := io.ReadAll(r.Body)
		body <- data
		return false
	})
	phone := connect(t, h, false)
	phone.send(wire.Request{Op: wire.Start, CWD: project})
	phone.wait("snapshot")
	s := phone.wait("snapshot")
	if s.Options == nil || s.Options.Model != "fixture/fake" || !slices.Contains(s.Options.Models, "fixture/reason") {
		t.Fatalf("initial: %+v", s.Options)
	}
	send := func(op wire.Op, text string) {
		phone.send(wire.Request{Op: op, Text: text, Session: s.Session.ID, Epoch: s.Epoch})
	}
	send(wire.Model, "fixture/missing")
	phone.wait("error")
	send(wire.Model, "fixture/reason")
	o := phone.wait("options").Options
	if o.Model != "fixture/reason" || !slices.Contains(o.Levels, "high") {
		t.Fatalf("model: %+v", o)
	}
	send(wire.Thinking, "invalid")
	phone.wait("error")
	send(wire.Thinking, "high")
	for o.Thinking != "high" {
		o = phone.wait("options").Options
	}
	observer := connect(t, h, false)
	observer.send(wire.Request{Op: wire.Watch, Session: s.Session.ID})
	snap := observer.wait("snapshot")
	if snap.Control || snap.Options.Model != "fixture/reason" || snap.Options.Thinking != "high" {
		t.Fatal("wrong observer options")
	}
	send(wire.Prompt, "test model")
	phone.wait("delta")
	if !bytes.Contains(<-body, []byte(`"model":"reason"`)) {
		t.Fatal("wrong provider model")
	}
	send(wire.Model, "fixture/fake")
	phone.wait("error")
	send(wire.Stop, "")
	phone.wait("error")
	resume <- struct{}{}
	phone.wait("idle")
}

func TestProjectCommands(t *testing.T) {
	body := make(chan []byte, 1)
	h, project, resume := providerHub(t, func(_ http.ResponseWriter, r *http.Request) bool {
		data, _ := io.ReadAll(r.Body)
		body <- data
		return false
	})
	// Trust only the synthetic project for this test.
	command := h.command
	h.command = func(args ...string) *exec.Cmd {
		return command(append([]string{"--approve"}, args...)...)
	}
	for name, content := range map[string]string{
		"prompts/check.md":       "template-marker $1",
		"skills/sample/SKILL.md": "---\nname: sample\ndescription: Example\n---\nskill-marker",
	} {
		path := filepath.Join(project, ".pi", name)
		if err := os.MkdirAll(filepath.Dir(path), 0700); err != nil {
			t.Fatal(err)
		}
		if err := os.WriteFile(path, []byte(content), 0600); err != nil {
			t.Fatal(err)
		}
	}
	phone := connect(t, h, false)
	phone.send(wire.Request{Op: wire.Start, CWD: project})
	phone.wait("snapshot")
	s := phone.wait("snapshot")
	for _, c := range []wire.Command{{Name: "check", Source: "prompt"}, {Name: "skill:sample", Source: "skill"}, {Name: "remote-child", Source: "extension"}} {
		if !slices.Contains(s.Commands, c) {
			t.Fatalf("missing %v in %v", c, s.Commands)
		}
	}
	req := wire.Request{Op: wire.Prompt, Session: s.Session.ID, Epoch: s.Epoch}
	for _, req.Text = range []string{"/unknown secret", "/check\tsecret", "/remote-fork hidden", "/remote-session reload", " /check secret", "!echo secret", " !!echo secret"} {
		phone.send(req)
		if !strings.Contains(phone.wait("error").Error, "command unavailable") {
			t.Fatal("unexpected rejection")
		}
	}
	for command, marker := range map[string]string{"/check value": "template-marker value", "/skill:sample": "skill-marker"} {
		req.Text = command
		resume <- struct{}{}
		phone.send(req)
		phone.wait("idle")
		data := <-body
		if !bytes.Contains(data, []byte(marker)) || bytes.Contains(data, []byte("secret")) {
			t.Fatal("wrong command expansion")
		}
	}
}

func TestChildLinks(t *testing.T) {
	h, project, _ := fixtureHub(t)
	phone := connect(t, h, false)
	phone.send(wire.Request{Op: wire.Start, CWD: project})
	phone.wait("snapshot")
	parent := phone.wait("snapshot")
	phone.send(wire.Request{Op: wire.Child, Session: parent.Session.ID, Epoch: parent.Epoch, Text: "separate"})
	links := phone.wait("related")
	if len(links.Sessions) != 1 || links.Sessions[0].Parent != parent.Session.ID || links.Sessions[0].ParentPiID != parent.Session.PiID || !links.Control {
		t.Fatal("child did not appear in the parent")
	}
	if ack := phone.wait("ack"); ack.ID != phone.id || ack.Receipt != "launched" || links.Session.ViewID == "" || links.Session.ViewID != parent.Session.ViewID {
		t.Fatal("child launch lost the receipt or parent view")
	}
	child := links.Sessions[0]
	phone.send(wire.Request{Op: wire.Watch, Session: child.ID})
	snap := phone.wait("snapshot")
	if snap.Control || len(snap.Sessions) != 1 || snap.Sessions[0].ID != parent.Session.ID {
		t.Fatal("wrong parent or automatic takeover")
	}
	if snap.Delta == "" {
		phone.wait("delta")
	}
	phone.send(wire.Request{Op: wire.Take, Session: child.ID, Epoch: snap.Epoch})
	owner := phone.wait("control")
	phone.send(wire.Request{Op: wire.Abort, Session: child.ID, Epoch: owner.Epoch})
	phone.wait("idle")
	phone.send(wire.Request{Op: wire.Watch, Session: parent.Session.ID, PiID: "wrong"})
	phone.wait("error")
	phone.send(wire.Request{Op: wire.Watch, Session: parent.Session.ID, PiID: parent.Session.PiID})
	back := phone.wait("snapshot")
	if back.Control || back.Session.PiID != parent.Session.PiID || len(back.Sessions) != 1 || back.Sessions[0].ID != child.ID {
		t.Fatal("parent did not retain the child link")
	}
	phone.send(wire.Request{Op: wire.Child, Session: parent.Session.ID, Epoch: parent.Epoch, Text: "stale"})
	phone.wait("error")
}

func TestReconnectDuringToolOutput(t *testing.T) {
	var called atomic.Bool
	h, project, resume := providerHub(t, func(w http.ResponseWriter, _ *http.Request) bool {
		if called.Swap(true) {
			return false
		}
		fmt.Fprint(w, `data: {"choices":[{"index":0,"delta":{"role":"assistant","tool_calls":[{"index":0,"id":"call_1","type":"function","function":{"name":"bash","arguments":"{\"command\":\"echo partial; until test -e done; do sleep 0.05; done; echo complete\",\"timeout\":10}"}}]},"finish_reason":"tool_calls"}]}`+"\n\ndata: [DONE]\n\n")
		return true
	})
	phone := connect(t, h, false)
	phone.send(wire.Request{Op: wire.Start, CWD: project})
	phone.wait("snapshot")
	ready := phone.wait("snapshot")
	phone.send(wire.Request{Op: wire.Prompt, Session: ready.Session.ID, Epoch: ready.Epoch, Text: "show progress"})
	phone.wait("tools")
	partial := phone.wait("tools").Tools
	if len(partial) != 1 || partial[0].Tool != "bash" || partial[0].CallID == "" || partial[0].Target != "" || !strings.Contains(partial[0].Text, "partial") {
		t.Fatal("missing partial tool output")
	}
	phone.conn.Close()
	phone = connect(t, h, false)
	phone.send(wire.Request{Op: wire.Watch, Session: ready.Session.ID})
	snapshot := phone.wait("snapshot")
	if snapshot.Control || len(snapshot.Tools) != 1 || snapshot.Tools[0] != partial[0] {
		t.Fatal("wrong tool snapshot after reconnect")
	}
	if err := os.WriteFile(filepath.Join(project, "done"), nil, 0600); err != nil {
		t.Fatal(err)
	}
	result := phone.wait("message").Messages
	if len(result) != 1 || result[0].CallID != partial[0].CallID || result[0].Role != "toolResult" || !strings.Contains(result[0].Text, "partial\ncomplete") {
		t.Fatal("missing final tool output")
	}
	resume <- struct{}{}
	phone.wait("idle")
}

func TestPhoneToolResults(t *testing.T) {
	var calls atomic.Int32
	h, project, resume := providerHub(t, func(w http.ResponseWriter, _ *http.Request) bool {
		n := calls.Add(1)
		if n > 2 {
			return false
		}
		file := "fixture.txt"
		if n == 2 {
			file = "missing.txt"
		}
		fmt.Fprintf(w, `data: {"choices":[{"index":0,"delta":{"role":"assistant","tool_calls":[{"index":0,"id":"call_%d","type":"function","function":{"name":"read","arguments":"{\"path\":\"%s\"}"}}]},"finish_reason":"tool_calls"}]}`+"\n\ndata: [DONE]\n\n", n, file)
		return true
	})
	if err := os.WriteFile(filepath.Join(project, "fixture.txt"), []byte("sample result"), 0600); err != nil {
		t.Fatal(err)
	}
	phone := connect(t, h, false)
	phone.send(wire.Request{Op: wire.Start, CWD: project})
	phone.wait("snapshot")
	ready := phone.wait("snapshot")
	phone.send(wire.Request{Op: wire.Prompt, Session: ready.Session.ID, Epoch: ready.Epoch, Text: "read fixtures"})
	for _, role := range []string{"toolResult", "toolError"} {
		tools := phone.wait("tools").Tools
		if len(tools) != 1 || tools[0].Text != "read" || tools[0].Tool != "read" || tools[0].Target == "" {
			t.Fatal("missing read progress")
		}
		if len(phone.wait("tools").Tools) != 0 {
			t.Fatal("completed tool still active")
		}
		messages := phone.wait("message").Messages
		if len(messages) != 1 || messages[0].Role != role || !strings.HasPrefix(messages[0].Text, "read\n") {
			t.Fatalf("missing %s", role)
		}
		if messages[0].CallID != tools[0].CallID || messages[0].Target != tools[0].Target {
			t.Fatal("tool result lost its identity or target")
		}
		if role == "toolResult" && !strings.Contains(messages[0].Text, "sample result") {
			t.Fatal("missing file content")
		}
	}
	phone.wait("delta")
	resume <- struct{}{}
	phone.wait("idle")
}

func TestImagePrompt(t *testing.T) {
	const png = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
	data, err := base64.StdEncoding.DecodeString(png)
	if err != nil {
		t.Fatal(err)
	}
	h, project, resume := providerHub(t, func(_ http.ResponseWriter, r *http.Request) bool {
		body, err := io.ReadAll(r.Body)
		if err != nil || !bytes.Contains(body, []byte("data:image/png;base64,"+png)) || !bytes.Contains(body, []byte("describe fixture")) {
			t.Error("provider did not receive the image and prompt")
		}
		return false
	})
	phone := connect(t, h, false)
	phone.send(wire.Request{Op: wire.Start, CWD: project})
	phone.wait("snapshot")
	ready := phone.wait("snapshot")
	req := wire.Request{Op: wire.Prompt, Session: ready.Session.ID, Epoch: ready.Epoch, Text: "describe fixture",
		Image: &wire.Attachment{MimeType: "image/jpeg", Data: data}}
	phone.send(req)
	phone.wait("error")
	req.Image.MimeType = "image/png"
	phone.send(req)
	// Pi can emit a message with no visible content before the user prompt.
	got := phone.wait("message").Messages
	for len(got) == 0 {
		got = phone.wait("message").Messages
	}
	if len(got) != 1 || got[0].Role != "user" || got[0].Text != "describe fixture\n[Image]" {
		t.Fatal("wrong transcript placeholder")
	}
	phone.wait("delta")
	resume <- struct{}{}
	phone.wait("idle")
}

func TestStopRestoresQueueToPC(t *testing.T) {
	h, project, resume := fixtureHub(t)
	phone := connect(t, h, false)
	phone.send(wire.Request{Op: wire.Start, CWD: project})
	phone.wait("snapshot")
	s := phone.wait("snapshot")
	id := s.Session.ID
	phone.send(wire.Request{Op: wire.Prompt, Session: id, Epoch: s.Epoch, Text: "first"})
	phone.wait("delta")
	phone.send(wire.Request{Op: wire.Queue, Session: id, Epoch: s.Epoch, Text: "recover me"})
	phone.wait("ack")
	phone.send(wire.Request{Op: wire.Abort, Session: id, Epoch: s.Epoch})
	phone.wait("idle")
	pc := connect(t, h, true)
	pc.send(wire.Request{Op: wire.Watch, Session: id})
	pc.wait("snapshot")
	pc.send(wire.Request{Op: wire.Take, Session: id, Epoch: s.Epoch})
	owner := pc.wait("control")
	pc.send(wire.Request{Op: wire.Keys, Session: id, Epoch: owner.Epoch, Data: []byte("\r")})
	if messages := phone.wait("message").Messages; len(messages) != 1 || messages[0].Role != "user" || messages[0].Text != "recover me" {
		t.Fatal("Enter did not submit the restored draft")
	}
	resume <- struct{}{}
	phone.wait("idle")
}

func TestBridgeReceipts(t *testing.T) {
	h, project, resume := fixtureHub(t)
	phone := connect(t, h, false)
	phone.send(wire.Request{Op: wire.Start, CWD: project})
	phone.wait("snapshot")
	s := phone.wait("snapshot")
	prompt := wire.Request{Op: wire.Prompt, Session: s.Session.ID, Epoch: s.Epoch, Text: "first"}
	phone.send(prompt)
	if f := phone.wait("ack"); f.ID != phone.id || f.Receipt != "dispatched" {
		t.Fatal("missing bridge dispatch")
	}
	phone.wait("delta")
	prompt.Text = "busy"
	phone.send(prompt)
	if f := phone.wait("error"); f.ID != phone.id || !strings.Contains(f.Error, "busy") {
		t.Fatal("uncorrelated rejection", f)
	}
	resume <- struct{}{}
	phone.wait("idle")
}

func TestBusyInput(t *testing.T) {
	for _, op := range []wire.Op{wire.Steer, wire.Queue} {
		t.Run(string(op), func(t *testing.T) {
			h, project, resume := fixtureHub(t)
			phone := connect(t, h, false)
			phone.send(wire.Request{Op: wire.Start, CWD: project})
			phone.wait("snapshot")
			ready := phone.wait("snapshot")
			input := wire.Request{Op: op, Session: ready.Session.ID, Epoch: ready.Epoch, Text: "next"}
			phone.send(input)
			if phone.wait("error").Error == "" {
				t.Fatal("idle input accepted")
			}
			phone.send(wire.Request{Op: wire.Prompt, Session: ready.Session.ID, Epoch: ready.Epoch, Text: "first"})
			phone.wait("delta")
			phone.send(input)
			phone.wait("ack")
			resume <- struct{}{}
			for {
				f := phone.wait("message")
				if len(f.Messages) == 1 && f.Messages[0].Role == "user" {
					if f.Messages[0].Text != input.Text {
						t.Fatal("wrong next prompt")
					}
					break
				}
			}
			if phone.wait("delta").Delta != "one" {
				t.Fatal("missing second reply")
			}
			resume <- struct{}{}
			phone.wait("idle")
		})
	}
}

func TestServiceHandoff(t *testing.T) {
	h, project, resume := fixtureHub(t)
	pc, phone := connect(t, h, true), connect(t, h, false)
	pc.send(wire.Request{Op: wire.Start, CWD: project})
	initial := pc.wait("snapshot")
	if !initial.Control {
		t.Fatal("creator lacks control")
	}
	ready := pc.wait("control")
	id := ready.Session.ID
	if ready.Session.PiID == "" {
		t.Fatal("Pi did not register")
	}
	phone.send(wire.Request{Op: wire.Watch, Session: id})
	phone.wait("snapshot")
	pc.send(wire.Request{Op: wire.Keys, Session: id, Epoch: ready.Epoch, Data: []byte("hello\r")})
	if phone.wait("delta").Delta != "one" {
		t.Fatal("missing first delta")
	}
	phone.send(wire.Request{Op: wire.Take, Session: id, Epoch: ready.Epoch})
	current := phone.wait("control")
	if !current.Control || pc.wait("control").Control {
		t.Fatal("wrong owner")
	}
	pc.send(wire.Request{Op: wire.Keys, Session: id, Epoch: ready.Epoch, Data: []byte("\x1b")})
	pc.wait("error")
	phone.conn.Close()
	released := pc.wait("control")
	phone = connect(t, h, false)
	phone.send(wire.Request{Op: wire.Watch, Session: id})
	snapshot := phone.wait("snapshot")
	if snapshot.Session.ViewID == "" || snapshot.Session.ViewID != ready.Session.ViewID || snapshot.Control || snapshot.Delta != "one" || snapshot.Session.PiID != ready.Session.PiID {
		t.Fatal("lost partial response")
	}
	resume <- struct{}{}
	if phone.wait("delta").Delta != "two" {
		t.Fatal("missing second delta")
	}
	phone.wait("idle")
	phone.send(wire.Request{Op: wire.Take, Session: id, Epoch: released.Epoch})
	owner := phone.wait("control")
	phone.send(wire.Request{Op: wire.Prompt, Session: id, Epoch: owner.Epoch, Text: "/remote-child separate"})
	phone.wait("ack")
	var child string
	for limit := time.Now().Add(5 * time.Second); time.Now().Before(limit); {
		phone.send(wire.Request{Op: wire.List})
		for _, info := range phone.wait("sessions").Sessions {
			if info.Parent == id && info.Live && info.Busy {
				child = info.ID
			}
		}
		if child != "" {
			break
		}
		time.Sleep(30 * time.Millisecond)
	}
	if child == "" {
		t.Fatal("no live child")
	}
	phone.send(wire.Request{Op: wire.Watch, Session: child})
	snap := phone.wait("snapshot")
	phone.send(wire.Request{Op: wire.Take, Session: child, Epoch: snap.Epoch})
	control := phone.wait("control")
	phone.send(wire.Request{Op: wire.Abort, Session: child, Epoch: control.Epoch})
	phone.wait("idle")
	phone.send(wire.Request{Op: wire.Prompt, Session: child, Epoch: control.Epoch, Text: "next"})
	phone.wait("delta")
	resume <- struct{}{}
	phone.wait("idle")
}
