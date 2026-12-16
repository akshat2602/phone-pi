package main

import (
	"bytes"
	"context"
	"os/exec"
	"strings"
	"testing"
)

func TestTailnetStatus(t *testing.T) {
	const online = `{"BackendState":"Running","Self":{"Online":true},"TailscaleIPs":["::1","100.64.1.2"]}`
	if addr, err := tailAddress([]byte(online)); err != nil || addr.String() != "100.64.1.2:8443" {
		t.Fatal("no tailnet address")
	}
	for _, status := range []string{"", "{}", strings.Replace(online, "Running", "Stopped", 1), strings.Replace(online, "true", "false", 1), strings.Replace(online, "100.64.1.2", "192.168.1.1", 1)} {
		if _, err := tailAddress([]byte(status)); err == nil {
			t.Fatal("accepted offline or invalid tailnet")
		}
	}
	t.Setenv("PATH", t.TempDir())
	t.Setenv("XDG_RUNTIME_DIR", t.TempDir())
	if _, err := tailnet(context.Background()); err == nil {
		t.Fatal("missing Tailscale accepted")
	}
	for _, cmd := range []string{"pair", "list", "revoke"} {
		if err := run([]string{cmd}); err == nil || !strings.Contains(err.Error(), "Tailscale") {
			t.Fatalf("%s: %v", cmd, err)
		}
	}
}

func TestTerminalQR(t *testing.T) {
	if _, err := exec.LookPath("qrencode"); err != nil {
		t.Skip("qrencode not installed")
	}
	var out bytes.Buffer
	if err := printQR(&out, "synthetic-secret"); err != nil {
		t.Fatal(err)
	}
	if bytes.Contains(out.Bytes(), []byte("synthetic-secret")) || !strings.Contains(out.String(), "█") {
		t.Fatal("expected terminal QR only")
	}
}
