// Package pair binds access to one Android Keystore public key over mutual TLS.
package pair

import (
	"context"
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/sha256"
	"crypto/subtle"
	"crypto/tls"
	"crypto/x509"
	"crypto/x509/pkix"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"errors"
	"math/big"
	"net"
	"net/http"
	"net/netip"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"syscall"
	"time"

	"github.com/coder/websocket"
	"remote-pi/internal/wire"
)

const lifetime = 2 * time.Minute

type identity struct {
	Certificate []byte `json:"certificate"`
	Private     []byte `json:"private"`
	Phone       string `json:"phone,omitempty"`
}

type approval struct {
	key  string
	done chan bool
}

type Pair struct {
	mu            sync.Mutex
	state         identity
	file, address string
	token         string
	qr            bool
	expiry        time.Time
	pending       *approval
	active        map[*websocket.Conn]chan struct{}
	closed        bool
	notify        func(string)
	serve         func(net.Conn)
}

func Address(value string) (netip.AddrPort, error) {
	addr, err := netip.ParseAddrPort(value)
	if err != nil || addr.Port() == 0 || !netip.MustParsePrefix("100.64.0.0/10").Contains(addr.Addr()) {
		return netip.AddrPort{}, errors.New("use a Tailscale IPv4 address with a port")
	}
	return addr, nil
}

func Open(dir string, addr netip.AddrPort, notify func(string), serve func(net.Conn)) (*Pair, *tls.Config, error) {
	if err := os.MkdirAll(dir, 0700); err != nil {
		return nil, nil, err
	}
	info, err := os.Lstat(dir)
	if err != nil || !info.IsDir() || info.Mode().Perm()&0077 != 0 || info.Sys().(*syscall.Stat_t).Uid != uint32(os.Getuid()) {
		return nil, nil, errors.New("unsafe pairing directory")
	}
	p := &Pair{
		file: filepath.Join(dir, "pair.json"), address: addr.String(),
		notify: notify, serve: serve, active: make(map[*websocket.Conn]chan struct{}),
	}
	data, err := os.ReadFile(p.file)
	if errors.Is(err, os.ErrNotExist) {
		key, err := ecdsa.GenerateKey(elliptic.P256(), rand.Reader)
		if err != nil {
			return nil, nil, err
		}
		serial, err := rand.Int(rand.Reader, new(big.Int).Lsh(big.NewInt(1), 128))
		if err != nil {
			return nil, nil, err
		}
		now := time.Now()
		cert := &x509.Certificate{
			SerialNumber: serial, Subject: pkix.Name{CommonName: "Remote Pi"},
			NotBefore: now.Add(-time.Hour), NotAfter: now.AddDate(5, 0, 0),
			IPAddresses: []net.IP{addr.Addr().AsSlice()}, KeyUsage: x509.KeyUsageDigitalSignature,
			ExtKeyUsage: []x509.ExtKeyUsage{x509.ExtKeyUsageServerAuth},
		}
		p.state.Certificate, err = x509.CreateCertificate(rand.Reader, cert, cert, &key.PublicKey, key)
		if err != nil {
			return nil, nil, err
		}
		p.state.Private, err = x509.MarshalECPrivateKey(key)
		if err != nil {
			return nil, nil, err
		}
		if err = p.save(""); err != nil {
			return nil, nil, err
		}
	} else if err != nil {
		return nil, nil, err
	} else if err = json.Unmarshal(data, &p.state); err != nil {
		return nil, nil, err
	}
	key, err := x509.ParseECPrivateKey(p.state.Private)
	if err != nil {
		return nil, nil, err
	}
	leaf, err := x509.ParseCertificate(p.state.Certificate)
	if err != nil {
		return nil, nil, err
	}
	if !key.PublicKey.Equal(leaf.PublicKey) || leaf.VerifyHostname(addr.Addr().String()) != nil || time.Now().After(leaf.NotAfter) {
		return nil, nil, errors.New("PC identity expired or does not match this address")
	}
	cert := tls.Certificate{Certificate: [][]byte{leaf.Raw}, PrivateKey: key, Leaf: leaf}
	// TLS verifies possession. Each request must also match the approved key or a live invitation.
	cfg := &tls.Config{MinVersion: tls.VersionTLS13, Certificates: []tls.Certificate{cert}, ClientAuth: tls.RequireAnyClientCert, SessionTicketsDisabled: true}
	return p, cfg, nil
}

func (p *Pair) save(phone string) error {
	next := p.state
	next.Phone = phone
	data, err := json.Marshal(next)
	if err != nil {
		return err
	}
	file, err := os.CreateTemp(filepath.Dir(p.file), "pair-*")
	if err != nil {
		return err
	}
	defer os.Remove(file.Name())
	_, err = file.Write(data)
	if err == nil {
		err = file.Sync()
	}
	closeErr := file.Close()
	if err != nil {
		return err
	}
	if closeErr != nil {
		return closeErr
	}
	if err = os.Rename(file.Name(), p.file); err != nil {
		return err
	}
	dir, err := os.Open(filepath.Dir(p.file))
	if err != nil {
		return err
	}
	defer dir.Close()
	if err := dir.Sync(); err != nil {
		return err
	}
	p.state = next
	return nil
}

func (p *Pair) Invite() (string, error) { return p.invite(false) }

// InviteQR grants one scan from the private PC terminal without a second prompt.
func (p *Pair) InviteQR() (string, error) { return p.invite(true) }

func (p *Pair) invite(qr bool) (string, error) {
	p.mu.Lock()
	defer p.mu.Unlock()
	if p.closed || p.state.Phone != "" {
		return "", errors.New("revoke the current pair first")
	}
	p.reject()
	p.qr = qr
	p.token = rand.Text()
	p.expiry = time.Now().Add(lifetime)
	return strings.Join([]string{"rp1", p.address, base64.RawURLEncoding.EncodeToString(p.state.Certificate), p.token}, "|"), nil
}

func (p *Pair) reject() {
	p.token = ""
	if p.pending != nil {
		p.pending.done <- false
		p.pending = nil
	}
}

func (p *Pair) Approve(code string) error {
	p.mu.Lock()
	defer p.mu.Unlock()
	a := p.pending
	if p.closed || a == nil || time.Now().After(p.expiry) || code != a.key[:16] {
		return errors.New("no matching phone request")
	}
	if err := p.save(a.key); err != nil {
		return err
	}
	a.done <- true
	p.pending = nil
	return nil
}

// Close drops live connections. Revoke also removes the persistent phone key.
func (p *Pair) Close(revoke bool) error {
	p.mu.Lock()
	if !revoke {
		p.closed = true
	}
	p.reject()
	var err error
	if revoke {
		err = p.save("")
		if err != nil {
			p.closed = true
		}
	}
	live := p.active
	p.active = make(map[*websocket.Conn]chan struct{})
	p.mu.Unlock()
	for c, done := range live {
		c.CloseNow()
		<-done
	}
	return err
}

func (p *Pair) request(ctx context.Context, key, token string) bool {
	p.mu.Lock()
	if p.closed || p.state.Phone != "" || p.token == "" || subtle.ConstantTimeCompare([]byte(token), []byte(p.token)) != 1 || time.Now().After(p.expiry) {
		p.mu.Unlock()
		return false
	}
	p.token = ""
	if p.qr {
		err := p.save(key)
		p.mu.Unlock()
		return err == nil
	}
	a := &approval{key: key, done: make(chan bool, 1)}
	p.pending = a
	remaining := time.Until(p.expiry)
	p.mu.Unlock()
	p.notify(key[:16])
	select {
	case ok := <-a.done:
		return ok
	case <-ctx.Done():
	case <-time.After(remaining):
	}
	p.mu.Lock()
	if p.pending == a {
		p.pending = nil
	}
	p.mu.Unlock()
	return false
}

func (p *Pair) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	w.Header().Set("Cache-Control", "no-store")
	if r.TLS == nil || len(r.TLS.PeerCertificates) == 0 || r.Header.Get("Origin") != "" {
		w.WriteHeader(http.StatusForbidden)
		return
	}
	sum := sha256.Sum256(r.TLS.PeerCertificates[0].RawSubjectPublicKeyInfo)
	key := hex.EncodeToString(sum[:])
	if r.Method == http.MethodPost && r.URL.Path == "/pair" {
		if !p.request(r.Context(), key, r.Header.Get("Remote-Pi-Invite")) {
			w.WriteHeader(http.StatusForbidden)
			return
		}
		w.WriteHeader(http.StatusNoContent)
		return
	}
	p.mu.Lock()
	allowed := !p.closed && p.state.Phone == key
	p.mu.Unlock()
	if !allowed || r.Method != http.MethodGet || r.URL.Path != "/session" {
		w.WriteHeader(http.StatusForbidden)
		return
	}
	ws, err := websocket.Accept(w, r, nil)
	if err != nil {
		return
	}
	defer ws.CloseNow()
	stream := websocket.NetConn(context.Background(), ws, websocket.MessageText)
	ws.SetReadLimit(wire.MaxRequest)
	p.mu.Lock()
	if p.closed || p.state.Phone != key {
		p.mu.Unlock()
		return
	}
	done := make(chan struct{})
	p.active[ws] = done
	p.mu.Unlock()
	defer func() {
		p.mu.Lock()
		delete(p.active, ws)
		close(done)
		p.mu.Unlock()
	}()
	p.serve(stream)
}
