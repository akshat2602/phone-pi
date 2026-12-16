package pair

import (
	"context"
	"crypto/sha256"
	"crypto/tls"
	"crypto/x509"
	"encoding/base64"
	"encoding/hex"
	"io"
	"net"
	"net/http"
	"net/http/httptest"
	"net/netip"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"

	"github.com/coder/websocket"
)

func TestPrivateAddress(t *testing.T) {
	for _, v := range []string{"0.0.0.0:8443", "[::]:8080", "127.0.0.1:30", "100.128.0.1:30", "100.64.0.1:0", "bad"} {
		if _, err := Address(v); err == nil {
			t.Fatal(v)
		}
	}
	if _, err := Address("100.64.0.1:8443"); err != nil {
		t.Fatal(err)
	}
}

func TestPair(t *testing.T) {
	addr := netip.MustParseAddrPort("127.0.0.1:8443")
	pending := make(chan string, 2)
	dir := t.TempDir()
	open := func(path string) (*Pair, *tls.Config) {
		p, cfg, err := Open(filepath.Join(path, "private"), addr, func(key string) { pending <- key }, func(c net.Conn) { defer c.Close(); io.Copy(c, c) })
		if err != nil {
			t.Fatal(err)
		}
		return p, cfg
	}
	pc, config := open(dir)
	server := httptest.NewUnstartedServer(pc)
	server.TLS = config
	server.StartTLS()
	defer server.Close()
	defer pc.Close(false)
	root := x509.NewCertPool()
	root.AddCert(config.Certificates[0].Leaf)
	device := func() (*http.Client, string) {
		_, cfg := open(t.TempDir())
		cert := cfg.Certificates[0]
		sum := sha256.Sum256(cert.Leaf.RawSubjectPublicKeyInfo)
		tr := &http.Transport{TLSClientConfig: &tls.Config{RootCAs: root, Certificates: []tls.Certificate{cert}}}
		t.Cleanup(tr.CloseIdleConnections)
		return &http.Client{Transport: tr, Timeout: 5 * time.Second}, hex.EncodeToString(sum[:])[:16]
	}
	phone, key := device()
	other, _ := device()
	invite := func() string {
		invitation, err := pc.Invite()
		if err != nil {
			t.Fatal(err)
		}
		fields := strings.Split(invitation, "|")
		if len(fields) != 4 || fields[0] != "rp1" || fields[1] != addr.String() || fields[2] != base64.RawURLEncoding.EncodeToString(config.Certificates[0].Leaf.Raw) {
			t.Fatal("invalid invitation")
		}
		return fields[3]
	}
	post := func(c *http.Client, token string) int {
		req, _ := http.NewRequest(http.MethodPost, server.URL+"/pair", nil)
		req.Header.Set("Remote-Pi-Invite", token)
		resp, err := c.Do(req)
		if err != nil {
			t.Error(err)
			return 0
		}
		defer resp.Body.Close()
		return resp.StatusCode
	}
	denied := func(c *http.Client) {
		resp, err := c.Get(server.URL + "/session")
		if err != nil {
			t.Fatal(err)
		}
		defer resp.Body.Close()
		if resp.StatusCode != 403 {
			t.Fatalf("unexpected session response: %d", resp.StatusCode)
		}
	}
	denied(phone)
	expired := invite()
	pc.expiry = time.Now().Add(-time.Hour)
	if post(phone, expired) != 403 {
		t.Fatal("expired invitation accepted")
	}
	token := invite()
	result := make(chan int, 1)
	go func() { result <- post(phone, token) }()
	select {
	case got := <-pending:
		if got != key {
			t.Fatal("wrong key")
		}
	case <-time.After(3 * time.Second):
		t.Fatal("no pending request")
	}
	if post(other, token) != 403 || pc.Approve("wrong") == nil {
		t.Fatal("replay or mismatched approval")
	}
	denied(phone)
	if err := pc.Approve(key); err != nil {
		t.Fatal(err)
	}
	if <-result != 204 {
		t.Fatal("pair refused")
	}
	if _, err := pc.Invite(); err == nil {
		t.Fatal("second pair allowed")
	}
	denied(other)
	saved, _ := open(dir)
	if saved.state.Phone != pc.state.Phone || !strings.HasPrefix(saved.state.Phone, key) {
		t.Fatal("lost approved key")
	}
	info, err := os.Stat(pc.file)
	if err != nil || info.Mode().Perm() != 0600 {
		t.Fatal("insecure pair file")
	}
	ctx, cancel := context.WithTimeout(t.Context(), 4*time.Second)
	defer cancel()
	ws, _, err := websocket.Dial(ctx, server.URL+"/session", &websocket.DialOptions{HTTPClient: phone})
	if err != nil {
		t.Fatal(err)
	}
	defer ws.CloseNow()
	if err = ws.Write(ctx, websocket.MessageText, []byte("test\n")); err != nil {
		t.Fatal(err)
	}
	if _, data, err := ws.Read(ctx); err != nil || string(data) != "test\n" {
		t.Fatal("stream failed", err)
	}
	if err := pc.Close(true); err != nil {
		t.Fatal(err)
	}
	if _, _, err := ws.Read(ctx); err == nil || ctx.Err() != nil {
		t.Fatal("revocation did not close the stream")
	}
	denied(phone)
	reopened, _ := open(dir)
	if reopened.state.Phone != "" {
		t.Fatal("revoked key survived restart")
	}
	if post(phone, token) != 403 {
		t.Fatal("replayed old invitation")
	}
	next := invite()
	go func() { result <- post(other, next) }()
	select {
	case code := <-pending:
		if err := pc.Approve(code); err != nil {
			t.Fatal(err)
		}
	case <-time.After(3 * time.Second):
		t.Fatal("replacement failed")
	}
	if <-result != 204 {
		t.Fatal("replacement refused")
	}
	denied(phone)
	if err := pc.Close(true); err != nil {
		t.Fatal(err)
	}
	qr, err := pc.InviteQR()
	if err != nil {
		t.Fatal(err)
	}
	token = strings.Split(qr, "|")[3]
	if post(other, "invalid") != 403 || post(phone, token) != 204 || post(other, token) != 403 {
		t.Fatal("QR must grant access only once")
	}
	if _, err := pc.InviteQR(); err == nil {
		t.Fatal("second QR accepted")
	}
	if err := pc.Close(true); err != nil {
		t.Fatal(err)
	}
	if post(phone, token) != 403 {
		t.Fatal("QR replay after revocation")
	}
	qr, err = pc.InviteQR()
	if err != nil {
		t.Fatal(err)
	}
	pc.mu.Lock()
	pc.expiry = time.Now().Add(-time.Minute)
	pc.mu.Unlock()
	if post(other, strings.Split(qr, "|")[3]) != 403 {
		t.Fatal("expired QR accepted")
	}
}
