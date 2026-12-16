package main

import (
	"bufio"
	"context"
	"errors"
	"fmt"
	"io"
	"log"
	"net"
	"net/http"
	"net/netip"
	"os"
	"path/filepath"
	"strings"
	"syscall"
	"time"

	"remote-pi/internal/pair"
	"remote-pi/internal/service"
)

func startPhone(ctx context.Context, address string, h *service.Hub) (func(), error) {
	addr, err := pair.Address(address)
	if err != nil {
		return nil, err
	}
	dir, err := os.UserConfigDir()
	if err != nil {
		return nil, err
	}
	// Pairing material must not enter redirected output or service logs.
	tty, err := os.OpenFile("/dev/tty", os.O_RDWR, 0)
	if err != nil {
		return nil, errors.New("phone access needs an interactive terminal")
	}
	notify := func(code string) {
		fmt.Fprintf(tty, "Compare this code with the phone: %s\nIf it matches, type approve %s\n", code, code)
	}
	p, stop, err := listenPhone(ctx, dir, addr, notify, h)
	if err != nil {
		tty.Close()
		return nil, err
	}
	go func() {
		fmt.Fprintln(tty, "Type pair for a two-minute invitation or revoke to remove phone access.")
		lines := bufio.NewScanner(tty)
		for lines.Scan() {
			if err := console(p, tty, strings.Fields(lines.Text())); err != nil {
				fmt.Fprintln(tty, err)
			}
		}
		stop()
	}()
	return func() { stop(); tty.Close() }, nil
}

func listenPhone(ctx context.Context, dir string, addr netip.AddrPort, notify func(string), h *service.Hub) (*pair.Pair, func(), error) {
	// The address range alone does not prove that packets came from Tailscale.
	config := net.ListenConfig{Control: func(_, _ string, raw syscall.RawConn) error {
		var bindErr error
		err := raw.Control(func(fd uintptr) {
			bindErr = syscall.SetsockoptString(int(fd), syscall.SOL_SOCKET, syscall.SO_BINDTODEVICE, "tailscale0")
		})
		return errors.Join(err, bindErr)
	}}
	listener, err := config.Listen(ctx, "tcp4", addr.String())
	if err != nil {
		return nil, nil, err
	}
	p, tlsConfig, err := pair.Open(filepath.Join(dir, "remote-pi"), addr, notify, func(c net.Conn) { h.Serve(c, false) })
	if err != nil {
		listener.Close()
		return nil, nil, err
	}
	server := &http.Server{Handler: p, TLSConfig: tlsConfig, ReadHeaderTimeout: 5 * time.Second, IdleTimeout: 30 * time.Second, MaxHeaderBytes: 8192, ErrorLog: log.New(io.Discard, "", 0)}
	go func() {
		if err := server.ServeTLS(listener, "", ""); err != nil && !errors.Is(err, http.ErrServerClosed) {
			fmt.Fprintln(os.Stderr, "Phone access stopped.")
			p.Close(false)
		}
	}()
	return p, func() { server.Close(); p.Close(false) }, nil
}

func console(p *pair.Pair, out io.Writer, args []string) error {
	switch {
	case len(args) == 1 && args[0] == "pair":
		invite, err := p.Invite()
		if err != nil {
			return err
		}
		fmt.Fprintln(out, invite)
	case len(args) == 2 && args[0] == "approve":
		if err := p.Approve(args[1]); err != nil {
			return err
		}
		fmt.Fprintln(out, "Phone paired.")
	case len(args) == 1 && args[0] == "revoke":
		if err := p.Close(true); err != nil {
			return err
		}
		fmt.Fprintln(out, "Phone access revoked.")
	default:
		return errors.New("use pair, approve CODE, or revoke")
	}
	return nil
}
