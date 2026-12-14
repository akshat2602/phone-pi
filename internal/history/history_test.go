package history

import (
	"encoding/json"
	"os"
	"path/filepath"
	"slices"
	"strings"
	"testing"
	"time"
)

const header = `{"type":"session","version":3,"id":"saved-id","timestamp":"2024-12-03T14:00:00.000Z"}` + "\n"

func TestListSavedMetadata(t *testing.T) {
	base := t.TempDir()
	sessions := filepath.Join(base, "sessions")
	project := filepath.Join(sessions, "--synthetic-project--", "nested")
	custom := filepath.Join(base, "custom")
	cwd := filepath.Join(base, "missing project")
	encodedCWD, _ := json.Marshal(cwd)
	branch := writeSessionFile(t, project, "not-the-session-id.jsonl", strings.Join([]string{
		`{"type":"session","version":3,"id":"saved-id","cwd":` + string(encodedCWD) + `,"timestamp":"2024-12-03T14:00:00.000Z","parentSession":"parent.jsonl"}`,
		`{"type":"message","id":"start","parentId":null,"message":{"role":"user","content":"Synthetic prompt","timestamp":1733234401000}}`,
		`{"type":"session_info","id":"first","parentId":"start","name":"First name"}`,
		`{"type":"message","id":"tip","parentId":"first","message":{"role":"assistant","content":[],"timestamp":1733234404000}}`,
		`{"type":"session_info","id":"second","parentId":"start","name":" Latest name "}`,
		`{"type":"message","id":"other-tip","parentId":"second","message":{"role":"assistant","content":[],"timestamp":1733234402000}}`,
		`{"type":"message","message":{"role":"toolResult","content":[],"timestamp":1733234410000}}`,
	}, "\n"))
	unnamed := writeSessionFile(t, custom, "same-id.jsonl", header+
		`{"type":"message","timestamp":"2024-12-03T14:00:03.000Z","message":{"role":"user","content":"Not a session name"}}`+"\n"+
		`{"type":"session_info","name":"A name"}`+"\n"+
		`{"type":"session_info","name":" "}`)
	tieA := writeSessionFile(t, custom, "a.jsonl", header)
	tieB := writeSessionFile(t, custom, "b.jsonl", header+`{"type":"message","message":{"role":"user","content":"Not a session name"}}`)
	writeSessionFile(t, project, "plain.txt", header)

	got, err := List(custom, project, sessions, sessions+"/.", filepath.Join(base, "missing sessions"))
	want := []Saved{
		{ID: "saved-id", Path: branch, CWD: cwd, Name: "Latest name", Updated: 1733234404000},
		{ID: "saved-id", Path: unnamed, Updated: 1733234403000},
		{ID: "saved-id", Path: tieA, Updated: 1733234400000},
		{ID: "saved-id", Path: tieB, Updated: 1733234400000},
	}
	if err != nil || !slices.Equal(got, want) {
		t.Fatalf("List = %v, %v. Want %v", got, err, want)
	}
}

func TestListMalformedAndPartialRecords(t *testing.T) {
	root := t.TempDir()
	for name, body := range map[string]string{
		"empty":   "",
		"partial": `{"type":"session","id":`,
		"damaged": "not JSON\n" + header,
		"number":  `{"type":"session","id":12}` + "\n",
		"blank":   `{"type":"session","id":" "}` + "\n",
		"message": `{"type":"message","id":"not-a-session"}` + "\n" + header,
	} {
		writeSessionFile(t, root, name+".jsonl", body)
	}
	// Keep a valid record before an incomplete append. List must not repair the file.
	body := `{"type":"session","id":"valid","timestamp":"bad"}` + "\n" +
		`{"type":"session_info","name":` + "\n" +
		`{"type":"session_info","name":"Valid name"}` + "\n" +
		`{"type":"session_info","name":"Partial`
	path := writeSessionFile(t, root, "valid.jsonl", body)
	mtime := time.Unix(1000, 123000000)
	if err := os.Chtimes(path, mtime, mtime); err != nil {
		t.Fatal(err)
	}
	got, err := List(root)
	want := []Saved{{ID: "valid", Path: path, Name: "Valid name", Updated: mtime.UnixMilli()}}
	if err != nil || !slices.Equal(got, want) {
		t.Fatalf("List = %v, %v. Want %v", got, err, want)
	}
	data, err := os.ReadFile(path)
	if err != nil || string(data) != body {
		t.Fatalf("List changed the session file: %v", err)
	}
}

func TestListOversizeRecords(t *testing.T) {
	root := t.TempDir()
	long := strings.Repeat(" ", 2*(maxRecordBytes+1))
	writeSessionFile(t, root, "oversize-header.jsonl", long+header)
	path := writeSessionFile(t, root, "good.jsonl", header+
		`{"type":"message","message":{"role":"user","content":"`+long+`","timestamp":1733234410000}}`+"\n"+
		`{"type":"session_info","name":"After large message"}`+"\n"+
		long+`{"type":"session_info","name":"Over the limit"}`)
	got, err := List(root)
	want := []Saved{{ID: "saved-id", Path: path, Name: "After large message", Updated: 1733234400000}}
	if err != nil || !slices.Equal(got, want) {
		t.Fatalf("List = %v, %v. Want %v", got, err, want)
	}
}

func TestListSkipsLinks(t *testing.T) {
	root, outside := t.TempDir(), t.TempDir()
	path := writeSessionFile(t, outside, "nested/outside.jsonl", header)
	dirLink := filepath.Join(root, "link")
	if err := os.Symlink(outside, dirLink); err != nil {
		t.Fatal(err)
	}
	if err := os.Symlink(path, filepath.Join(root, "outside.jsonl")); err != nil {
		t.Fatal(err)
	}
	if got, err := List(root, dirLink, filepath.Join(dirLink, "nested")); err != nil || len(got) != 0 {
		t.Fatalf("List followed a link: %v, %v", got, err)
	}
}

func TestListRejectsRelativeRoot(t *testing.T) {
	if _, err := List("relative"); err == nil {
		t.Fatal("List accepted a relative root")
	}
}

func writeSessionFile(t *testing.T, dir, name, body string) string {
	t.Helper()
	path := filepath.Join(dir, name)
	if err := os.MkdirAll(filepath.Dir(path), 0700); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(path, []byte(body), 0600); err != nil {
		t.Fatal(err)
	}
	return path
}
