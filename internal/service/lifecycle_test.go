//go:build integration

package service

import (
	"bytes"
	"os"
	"os/exec"
	"path/filepath"
	"slices"
	"strings"
	"testing"
	"time"

	"remote-pi/internal/wire"
)

func TestPhoneTree(t *testing.T) {
	h, project, resume := fixtureHub(t)
	fixture := filepath.Join(t.TempDir(), "cancel-first.ts")
	if err := os.WriteFile(fixture, []byte(`export default function (pi) {
		let first = true;
		pi.on("session_before_tree", () => {
			if (first) {
				first = false;
				return { cancel: true };
			}
		});
	}`), 0600); err != nil {
		t.Fatal(err)
	}
	launch := h.command
	h.command = func(args ...string) *exec.Cmd { return launch(append(args, "-e", fixture)...) }
	phone := connect(t, h, false)
	phone.send(wire.Request{Op: wire.Start, CWD: project})
	phone.wait("snapshot")
	ready := phone.wait("snapshot")
	send := func(op wire.Op, text string) {
		phone.send(wire.Request{Op: op, Session: ready.Session.ID, Epoch: ready.Epoch, Text: text})
	}
	prompt := func(text string) {
		resume <- struct{}{}
		send(wire.Prompt, text)
		phone.wait("idle")
	}
	prompt("base")
	prompt("original")
	send(wire.ForkPoints, "")
	points := phone.wait("forkPoints").Messages
	send(wire.Navigate, points[0].EntryID)
	phone.wait("error")
	send(wire.Navigate, points[1].EntryID)
	canceled := phone.wait("snapshot")
	if canceled.Session.ViewID != ready.Session.ViewID || canceled.Epoch <= ready.Epoch || len(canceled.Messages) != 4 {
		t.Fatal("canceled navigation changed the view or retained the lease")
	}
	if phone.wait("error").Error != "Pi canceled navigation." {
		t.Fatal("missing cancellation")
	}
	ready = canceled
	send(wire.Navigate, points[1].EntryID)
	base := phone.wait("snapshot")
	if ready.Session.ViewID == "" || base.Session.ViewID == "" || base.Session.ViewID == ready.Session.ViewID {
		t.Fatal("navigation reused a view")
	}
	if base.Session.PiID != ready.Session.PiID || base.Epoch <= ready.Epoch || len(base.Messages) != 2 {
		t.Fatal("wrong navigation target or epoch")
	}
	send(wire.Prompt, "stale")
	phone.wait("error")
	ready = base
	prompt("alternative")
	send(wire.ForkPoints, "")
	tree := phone.wait("forkPoints").Messages
	if len(tree) != 6 || !tree[3].Inactive || tree[5].Inactive {
		t.Fatal("missing alternate branch")
	}
	send(wire.Fork, tree[3].EntryID)
	phone.wait("error")
	send(wire.Navigate, tree[3].EntryID)
	back := phone.wait("snapshot")
	if back.Session.PiID != base.Session.PiID || back.Epoch <= base.Epoch || len(back.Messages) != 4 || back.Messages[2].Text != "original" {
		t.Fatal("did not restore original branch")
	}
}

func TestCloneAndReload(t *testing.T) {
	h, project, resume := fixtureHub(t)
	phone := connect(t, h, false)
	phone.send(wire.Request{Op: wire.Start, CWD: project})
	phone.wait("snapshot")
	s := phone.wait("snapshot")
	send := func(op wire.Op, text string) {
		phone.send(wire.Request{Op: op, Session: s.Session.ID, Epoch: s.Epoch, Text: text})
	}
	resume <- struct{}{}
	send(wire.Prompt, "clone this")
	phone.wait("idle")
	send(wire.Clone, "")
	clone := phone.wait("snapshot")
	if clone.Session.PiID == s.Session.PiID || clone.Epoch <= s.Epoch || len(clone.Messages) != 2 || clone.Messages[1].Text != "onetwo" {
		t.Fatal("wrong clone history or identity")
	}
	send(wire.Reload, "")
	phone.wait("error")
	s = clone
	dir := filepath.Join(filepath.Dir(h.roots[0]), "prompts")
	if err := os.MkdirAll(dir, 0700); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(dir, "fresh.md"), []byte("new template"), 0600); err != nil {
		t.Fatal(err)
	}
	send(wire.Reload, "")
	updated := phone.wait("snapshot")
	if s.Session.ViewID == "" || updated.Session.ViewID != s.Session.ViewID {
		t.Fatal("reload replaced the active view")
	}
	if updated.Session.PiID != s.Session.PiID || updated.Epoch <= s.Epoch || !slices.Equal(updated.Messages, s.Messages) || !slices.Contains(updated.Commands, wire.Command{Name: "fresh", Source: "prompt"}) {
		t.Fatal("reload did not preserve identity and refresh commands")
	}
	send(wire.Clone, "")
	phone.wait("error")
}

func TestPhoneFork(t *testing.T) {
	h, project, resume := fixtureHub(t)
	phone := connect(t, h, false)
	phone.send(wire.Request{Op: wire.Start, CWD: project})
	phone.wait("snapshot")
	ready := phone.wait("snapshot")
	send := func(op wire.Op, text string) {
		phone.send(wire.Request{Op: op, Session: ready.Session.ID, Epoch: ready.Epoch, Text: text})
	}
	for _, text := range []string{"keep", "omit"} {
		send(wire.Prompt, text)
		phone.wait("delta")
		resume <- struct{}{}
		phone.wait("idle")
	}
	send(wire.ForkPoints, "")
	points := phone.wait("forkPoints").Messages
	if len(points) != 4 || points[1].Role != "assistant" || points[1].EntryID == "" {
		t.Fatal("missing fork points")
	}
	send(wire.Fork, "unknown")
	phone.wait("error")
	send(wire.Fork, points[1].EntryID)
	fork := phone.wait("snapshot")
	if fork.Session.ViewID == ready.Session.ViewID || fork.Session.PiID == ready.Session.PiID || fork.Epoch <= ready.Epoch || len(fork.Messages) != 2 || fork.Messages[0].Text != "keep" || fork.Messages[1].Text != "onetwo" {
		t.Fatal("wrong fork identity or branch")
	}
	send(wire.Fork, points[1].EntryID)
	phone.wait("error")
}

func TestPhoneRename(t *testing.T) {
	h, project, _ := fixtureHub(t)
	phone := connect(t, h, false)
	phone.send(wire.Request{Op: wire.Start, CWD: project})
	phone.wait("snapshot")
	ready := phone.wait("snapshot")
	request := wire.Request{Op: wire.Rename, Session: ready.Session.ID, Epoch: ready.Epoch, Text: "Demo\n/new"}
	phone.send(request)
	phone.wait("error")
	request.Text = "Mobile"
	phone.send(request)
	named := phone.wait("name")
	if named.Session.Name != request.Text || named.Session.PiID != ready.Session.PiID {
		t.Fatal("wrong name or session")
	}
	phone.send(wire.Request{Op: wire.Release, Session: request.Session, Epoch: request.Epoch})
	phone.wait("control")
	phone.send(request)
	phone.wait("error")
}

func TestLaptopSessionChanges(t *testing.T) {
	h, project, resume := fixtureHub(t)
	pc, phone := connect(t, h, true), connect(t, h, false)
	pc.send(wire.Request{Op: wire.Start, CWD: project})
	initial := pc.wait("snapshot")
	active := pc.wait("control")
	phone.send(wire.Request{Op: wire.Watch, Session: active.Session.ID})
	phone.wait("snapshot")
	keys := func(text string) {
		pc.send(wire.Request{Op: wire.Keys, Session: active.Session.ID, Epoch: active.Epoch, Data: []byte(text + "\r")})
	}
	keys("hello")
	phone.wait("delta")
	resume <- struct{}{}
	phone.wait("idle")
	keys("/name Checkpoint")
	if named := phone.wait("name"); named.Session.Name != "Checkpoint" || named.Session.PiID != active.Session.PiID {
		t.Fatal("rename lost session identity")
	}
	for _, cmd := range []string{"/clone", "/new"} {
		keys(cmd)
		updated := phone.wait("snapshot")
		if updated.Session.ID != initial.Session.ID || updated.Session.PiID == active.Session.PiID || updated.Epoch <= active.Epoch {
			t.Fatalf("bad identity after %s: %+v", cmd, updated)
		}
		if cmd == "/clone" && len(updated.Messages) < 2 || cmd == "/new" && len(updated.Messages) > 0 {
			t.Fatalf("wrong history after %s", cmd)
		}
		keys("stale")
		pc.wait("error")
		active = updated
	}
}

func TestTerminalReattach(t *testing.T) {
	h, project, resume := fixtureHub(t)
	phone := connect(t, h, false)
	phone.send(wire.Request{Op: wire.Start, CWD: project})
	phone.wait("snapshot")
	ready := phone.wait("snapshot")
	phone.send(wire.Request{Op: wire.Prompt, Session: ready.Session.ID, Epoch: ready.Epoch, Text: "redraw-marker"})
	phone.wait("delta")
	resume <- struct{}{}
	phone.wait("idle")
	pc := connect(t, h, true)
	pc.send(wire.Request{Op: wire.Watch, Session: ready.Session.ID})
	snap := pc.wait("snapshot")
	if len(snap.Data) != 0 || snap.Control {
		t.Fatal("unexpected terminal replay or takeover")
	}
	var screen bytes.Buffer
	for !bytes.Contains(screen.Bytes(), []byte("redraw-marker")) {
		screen.Write(pc.wait("terminal").Data)
	}
}

func TestDelayedPromptCannotCrossSessions(t *testing.T) {
	h, project, _ := fixtureHub(t)
	phone := connect(t, h, false)
	phone.send(wire.Request{Op: wire.Start, CWD: project})
	phone.wait("snapshot")
	ready := phone.wait("snapshot")
	h.mu.Lock()
	s := h.live[ready.Session.ID]
	err := s.write(action{Op: "prompt", PiID: "previous", Text: "late"})
	h.mu.Unlock()
	if err != nil {
		t.Fatal(err)
	}
	if phone.wait("error").Error != "Pi session changed" {
		t.Fatal("missing identity check")
	}
}

func questionHub(t *testing.T) (*Hub, string) {
	t.Helper()
	h, project, _ := fixtureHub(t)
	fixture, err := filepath.Abs("testdata/question.ts")
	if err != nil {
		t.Fatal(err)
	}
	launch := h.command
	h.command = func(args ...string) *exec.Cmd { return launch(append(args, "-e", fixture)...) }
	return h, project
}

func TestExtensionButton(t *testing.T) {
	h, project := questionHub(t)
	pc, phone := connect(t, h, true), connect(t, h, false)
	pc.send(wire.Request{Op: wire.Start, CWD: project})
	id := pc.wait("snapshot").Session.ID
	ready := pc.wait("control")
	phone.send(wire.Request{Op: wire.Watch, Session: id})
	s := phone.wait("snapshot")
	want := wire.Command{Name: "mark-ready", Source: "extension", Button: "Mark ready"}
	if !slices.Contains(s.Commands, want) {
		t.Fatal("missing native button")
	}
	for _, c := range s.Commands {
		if c.Button != "" && c != want {
			t.Fatal("invalid button definition")
		}
	}
	req := wire.Request{Op: wire.Button, Session: id, Epoch: ready.Epoch, Text: want.Name}
	phone.send(req)
	phone.wait("error")
	pc.send(wire.Request{Op: wire.Keys, Session: id, Epoch: ready.Epoch, Data: []byte("/mark-ready\r")})
	if phone.wait("name").Session.Name != "Ready" {
		t.Fatal("PC command failed")
	}
	phone.send(wire.Request{Op: wire.Take, Session: id, Epoch: ready.Epoch})
	req.Epoch = phone.wait("control").Epoch
	phone.send(wire.Request{Op: wire.Rename, Session: id, Epoch: req.Epoch, Text: "Before"})
	phone.wait("name")
	for _, name := range []string{"missing", "question", "mark-ready extra"} {
		req.Text = name
		phone.send(req)
		phone.wait("error")
	}
	req.Text = want.Name
	phone.send(req)
	if phone.wait("name").Session.Name != "Ready" {
		t.Fatal("button failed")
	}
}

func TestBuiltinExtensionWarnings(t *testing.T) {
	h, project, _ := fixtureHub(t)
	launch := h.command
	h.command = func(args ...string) *exec.Cmd {
		cmd := launch(args...)
		cmd.Args = slices.DeleteFunc(cmd.Args, func(arg string) bool { return arg == "--no-mcp" || arg == "--no-extensions" })
		return cmd
	}
	phone := connect(t, h, false)
	phone.send(wire.Request{Op: wire.Start, CWD: project})
	phone.wait("snapshot")
	s := phone.wait("snapshot")
	for command, warning := range map[string]string{
		"/llama":         "Configure llama.cpp",
		"/mcp reconnect": "No enabled MCP server to reconnect",
	} {
		name := strings.Fields(command)[0][1:]
		if !slices.ContainsFunc(s.Commands, func(c wire.Command) bool { return c.Name == name }) {
			t.Fatalf("missing built-in command %s", name)
		}
		phone.send(wire.Request{Op: wire.Prompt, Session: s.Session.ID, Epoch: s.Epoch, Text: command})
		panels := phone.wait("panels").Panels
		if !slices.ContainsFunc(panels, func(m wire.Message) bool { return strings.Contains(m.Text, warning) }) {
			t.Fatalf("missing warning for %s", command)
		}
	}
}

func TestDialogBoundaries(t *testing.T) {
	h, project := questionHub(t)
	phone := connect(t, h, false)
	phone.send(wire.Request{Op: wire.Start, CWD: project})
	phone.wait("snapshot")
	s := phone.wait("snapshot")
	id := s.Session.ID
	phone.send(wire.Request{Op: wire.Prompt, Session: id, Epoch: s.Epoch, Text: "/question overlap"})
	first := phone.wait("dialog").Dialog
	if first == nil || first.Kind != "confirm" || first.Title != "First" {
		t.Fatal("missing first question")
	}
	phone.send(wire.Request{Op: wire.Answer, Session: id, Epoch: s.Epoch, Dialog: first.ID, Text: "yes"})
	phone.wait("dismiss")
	if phone.wait("name").Session.Name != "First only" {
		t.Fatal("overlapping input changed the answer")
	}
	phone.send(wire.Request{Op: wire.Prompt, Session: id, Epoch: s.Epoch, Text: "/question custom"})
	custom := phone.wait("dialog").Dialog
	if custom == nil || custom.Kind != "custom" {
		t.Fatal("missing terminal dialog")
	}
	phone.send(wire.Request{Op: wire.Answer, Session: id, Epoch: s.Epoch, Dialog: custom.ID, Text: "yes"})
	phone.wait("error")
	pc := connect(t, h, true)
	pc.send(wire.Request{Op: wire.Watch, Session: id})
	pc.wait("snapshot")
	pc.send(wire.Request{Op: wire.Take, Session: id, Epoch: s.Epoch})
	owner := pc.wait("control")
	pc.send(wire.Request{Op: wire.Keys, Session: id, Epoch: owner.Epoch, Data: []byte("\r")})
	phone.wait("dismiss")
	if phone.wait("name").Session.Name != "PC confirmed" {
		t.Fatal("PC did not complete the custom dialog")
	}
}

func TestExtensionPanels(t *testing.T) {
	h, project := questionHub(t)
	phone := connect(t, h, false)
	phone.send(wire.Request{Op: wire.Start, CWD: project})
	phone.wait("snapshot")
	s := phone.wait("snapshot")
	send := func(arg string) {
		phone.send(wire.Request{Op: wire.Prompt, Session: s.Session.ID, Epoch: s.Epoch, Text: "/question " + arg})
	}
	send("panels")
	want := []wire.Message{
		{Role: "warning", Text: "Check output"},
		{Role: "status", Text: "Ready"},
		{Role: "widget", Text: "One\nTwo"},
		{Role: "widget", Text: "Use the PC for the terminal widget: clock"},
	}
	var panels []wire.Message
	for range 5 {
		panels = phone.wait("panels").Panels
	}
	if !slices.Equal(panels, want) {
		t.Fatalf("panels: %+v", panels)
	}
	observer := connect(t, h, false)
	observer.send(wire.Request{Op: wire.Watch, Session: s.Session.ID})
	if !slices.Equal(observer.wait("snapshot").Panels, want) {
		t.Fatal("missing panels after reconnect")
	}
	send("clear")
	for range 3 {
		panels = observer.wait("panels").Panels
	}
	if !slices.Equal(panels, want[:1]) {
		t.Fatal("stale panel")
	}
}

func TestOpenQuestionHandoff(t *testing.T) {
	h, project := questionHub(t)
	pc, phone := connect(t, h, true), connect(t, h, false)
	pc.send(wire.Request{Op: wire.Start, CWD: project})
	id := pc.wait("snapshot").Session.ID
	ready := pc.wait("control")
	phone.send(wire.Request{Op: wire.Watch, Session: id})
	phone.wait("snapshot")
	pc.send(wire.Request{Op: wire.Keys, Session: id, Epoch: ready.Epoch, Data: []byte("/question\r")})
	question := phone.wait("dialog").Dialog
	if question == nil || question.Kind != "confirm" {
		t.Fatal("missing confirmation")
	}
	phone.send(wire.Request{Op: wire.Take, Session: id, Epoch: ready.Epoch})
	taken := phone.wait("control")
	pc.send(wire.Request{Op: wire.Keys, Session: id, Epoch: ready.Epoch, Data: []byte("\x1b")})
	pc.wait("error")
	pc.send(wire.Request{Op: wire.Take, Session: id, Epoch: taken.Epoch})
	back := pc.wait("control")
	phone.send(wire.Request{Op: wire.Answer, Session: id, Epoch: taken.Epoch, Dialog: question.ID, Text: "no"})
	phone.wait("error")
	pc.send(wire.Request{Op: wire.Keys, Session: id, Epoch: back.Epoch, Data: []byte("\r")})
	phone.wait("dismiss")
	if phone.wait("name").Session.Name != "Accepted" {
		t.Fatal("wrong answer")
	}
	pc.send(wire.Request{Op: wire.Keys, Session: id, Epoch: back.Epoch, Data: []byte("/question\r")})
	q := phone.wait("dialog").Dialog
	if !q.Remote || q.Message != "Continue?" {
		t.Fatal("missing remote confirmation")
	}
	phone.send(wire.Request{Op: wire.Take, Session: id, Epoch: back.Epoch})
	owner := phone.wait("control")
	answer := func(op wire.Op, text string) {
		phone.send(wire.Request{Op: op, Session: id, Epoch: owner.Epoch, Dialog: q.ID, Text: text})
	}
	check := func(want string) {
		phone.wait("dismiss")
		if got := phone.wait("name").Session.Name; got != want {
			t.Fatalf("got %q want %q", got, want)
		}
	}
	answer(wire.Answer, "no")
	check("Declined")
	answer(wire.Answer, "yes")
	phone.wait("error")
	ask := func(kind string) {
		phone.send(wire.Request{Op: wire.Prompt, Session: id, Epoch: owner.Epoch, Text: "/question " + kind})
		q = phone.wait("dialog").Dialog
		if !q.Remote || (kind != "editor" && q.Deadline == 0) {
			t.Fatal("missing deadline")
		}
	}
	ask("select")
	if len(q.Choices) != 2 {
		t.Fatal("missing choices")
	}
	observer := connect(t, h, false)
	observer.send(wire.Request{Op: wire.Watch, Session: id})
	if d := observer.wait("snapshot").Dialog; d.ID != q.ID || d.Deadline != q.Deadline {
		t.Fatal("changed pending question")
	}
	answer(wire.Answer, "Other")
	phone.wait("error")
	answer(wire.Answer, "Second")
	check("Second")
	ask("input")
	answer(wire.CancelDialog, "")
	check("Canceled")
	ask("input")
	answer(wire.Answer, "Example")
	check("Example")
	ask("editor")
	if q.Kind != "editor" || q.Message != "First\nSecond" {
		t.Fatal("missing editor text")
	}
	answer(wire.Answer, "First\x00Third")
	phone.wait("error")
	answer(wire.Answer, "First\nThird")
	check("Edited")
	ask("editor")
	answer(wire.CancelDialog, "")
	check("Canceled")
	ask("input")
	answer(wire.Answer, "Before timeout")
	check("Before timeout")
	ask("timeout")
	check("Canceled")
	answer(wire.Answer, "late")
	phone.wait("error")
	ask("editor")
	pc.send(wire.Request{Op: wire.Take, Session: id, Epoch: owner.Epoch})
	local := pc.wait("control")
	for !local.Control {
		local = pc.wait("control")
	}
	pc.send(wire.Request{Op: wire.Keys, Session: id, Epoch: local.Epoch, Data: []byte("\r")})
	check("Original")
}

func TestTrustPrompt(t *testing.T) {
	h, project, _ := fixtureHub(t)
	pi := filepath.Join(project, ".pi")
	if err := os.Mkdir(pi, 0700); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(pi, "settings.json"), []byte(`{}`), 0600); err != nil {
		t.Fatal(err)
	}
	pc := connect(t, h, true)
	pc.send(wire.Request{Op: wire.Start, CWD: project})
	pc.wait("snapshot")
	var buf bytes.Buffer
	pc.conn.SetReadDeadline(time.Now().Add(5 * time.Second))
	for !bytes.Contains(buf.Bytes(), []byte("Trust project folder?")) {
		var f wire.Frame
		if err := pc.dec.Decode(&f); err != nil {
			t.Fatal(err)
		}
		if f.Type == "control" || f.Type == "exit" {
			t.Fatalf("Pi skipped the trust decision: %s", f.Type)
		}
		buf.Write(f.Data)
	}
}
