//go:build integration

package service

import (
	"context"
	"crypto/sha256"
	"crypto/tls"
	"crypto/x509"
	"encoding/hex"
	"encoding/json"
	"net"
	"net/http"
	"net/http/httptest"
	"net/netip"
	"path/filepath"
	"strings"
	"testing"
	"time"

	"github.com/coder/websocket"
	"remote-pi/internal/pair"
	"remote-pi/internal/wire"
)

func TestPairedStream(t *testing.T) {
	h, project, resume := fixtureHub(t)
	ctx, cancel := context.WithTimeout(t.Context(), 15*time.Second)
	defer cancel()
	loop := netip.MustParseAddrPort("127.0.0.1:8443")
	pending := make(chan string, 1)
	pc, cfg, err := pair.Open(filepath.Join(t.TempDir(), "pc"), loop, func(key string) { pending <- key }, func(c net.Conn) { h.Serve(c, false) })
	if err != nil {
		t.Fatal(err)
	}
	server := httptest.NewUnstartedServer(pc)
	server.TLS = cfg
	server.StartTLS()
	defer server.Close()
	defer pc.Close(false)
	_, device, err := pair.Open(filepath.Join(t.TempDir(), "phone"), loop, nil, nil)
	if err != nil {
		t.Fatal(err)
	}
	cert := device.Certificates[0]
	hash := sha256.Sum256(cert.Leaf.RawSubjectPublicKeyInfo)
	roots := x509.NewCertPool()
	roots.AddCert(cfg.Certificates[0].Leaf)
	httpClient := &http.Client{Transport: &http.Transport{TLSClientConfig: &tls.Config{RootCAs: roots, Certificates: []tls.Certificate{cert}}}}
	defer httpClient.CloseIdleConnections()
	invite, err := pc.Invite()
	if err != nil {
		t.Fatal(err)
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, server.URL+"/pair", nil)
	if err != nil {
		t.Fatal(err)
	}
	req.Header.Set("Remote-Pi-Invite", strings.Split(invite, "|")[3])
	approved := make(chan int, 1)
	go func() {
		resp, err := httpClient.Do(req)
		if err != nil {
			approved <- 0
			return
		}
		resp.Body.Close()
		approved <- resp.StatusCode
	}()
	select {
	case code := <-pending:
		if code != hex.EncodeToString(hash[:8]) || pc.Approve(code) != nil {
			t.Fatal("wrong device")
		}
	case <-ctx.Done():
		t.Fatal("no approval request")
	}
	if <-approved != 204 {
		t.Fatal("pairing failed")
	}
	ws, _, err := websocket.Dial(ctx, server.URL+"/session", &websocket.DialOptions{HTTPClient: httpClient})
	if err != nil {
		t.Fatal(err)
	}
	defer ws.CloseNow()
	conn := websocket.NetConn(ctx, ws, websocket.MessageText)
	phone := testClient{t: t, conn: conn, enc: json.NewEncoder(conn), dec: json.NewDecoder(conn)}
	phone.send(wire.Request{Op: wire.Start, CWD: project})
	phone.wait("snapshot")
	ready := phone.wait("snapshot")
	if !ready.Ready || !ready.Control {
		t.Fatal("phone did not get control")
	}
	id := ready.Session.ID
	laptop := connect(t, h, true)
	laptop.send(wire.Request{Op: wire.Watch, Session: id})
	laptop.wait("snapshot")
	phone.send(wire.Request{Op: wire.Prompt, Session: id, Epoch: ready.Epoch, Text: "fixture"})
	if phone.wait("delta").Delta != "one" {
		t.Fatal("missing first delta")
	}
	laptop.send(wire.Request{Op: wire.Take, Session: id, Epoch: ready.Epoch})
	if phone.wait("control").Control || !laptop.wait("control").Control {
		t.Fatal("wrong control after takeover")
	}
	resume <- struct{}{}
	if phone.wait("delta").Delta != "two" {
		t.Fatal("lost reply after takeover")
	}
	phone.wait("idle")
	if err := pc.Close(true); err != nil {
		t.Fatal(err)
	}
	var frame wire.Frame
	if err := phone.dec.Decode(&frame); err == nil || ctx.Err() != nil {
		t.Fatal("revoked stream remained open")
	}
}
