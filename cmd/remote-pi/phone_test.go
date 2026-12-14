package main

import (
	"bytes"
	"net/netip"
	"path/filepath"
	"strings"
	"testing"

	"remote-pi/internal/pair"
)

func TestPhoneConsole(t *testing.T) {
	if _, err := startPhone(t.Context(), "0.0.0.0:8443", nil); err == nil {
		t.Fatal("wildcard address accepted")
	}
	p, _, err := pair.Open(filepath.Join(t.TempDir(), "private"), netip.MustParseAddrPort("100.64.0.1:8443"), nil, nil)
	if err != nil {
		t.Fatal(err)
	}
	var out bytes.Buffer
	if err := console(p, &out, []string{"pair"}); err != nil || !strings.HasPrefix(out.String(), "rp1|100.64.0.1:8443|") {
		t.Fatal("missing invitation", err)
	}
	if err := console(p, &out, []string{"approve", "unknown"}); err == nil {
		t.Fatal("unexpected approval")
	}
	if err := console(p, &out, []string{"revoke"}); err != nil {
		t.Fatal(err)
	}
}
