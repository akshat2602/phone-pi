package main

import (
	"bufio"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net"
	"net/netip"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"time"

	"remote-pi/internal/pair"
	"remote-pi/internal/service"
)

var offline = errors.New("Tailscale is unavailable. Connect this PC to your tailnet and try again")

func tailnet(ctx context.Context) (netip.AddrPort, error) {
	ctx, cancel := context.WithTimeout(ctx, 4*time.Second)
	defer cancel()
	data, err := exec.CommandContext(ctx, "tailscale", "status", "--json", "--peers=false").Output()
	if errors.Is(err, exec.ErrNotFound) {
		return netip.AddrPort{}, errors.New("Tailscale is not installed or not on PATH")
	}
	if err != nil {
		return netip.AddrPort{}, offline
	}
	return tailAddress(data)
}

func tailAddress(data []byte) (netip.AddrPort, error) {
	var status struct {
		BackendState string
		Self         struct{ Online bool }
		TailscaleIPs []string
	}
	if json.Unmarshal(data, &status) == nil && status.BackendState == "Running" && status.Self.Online {
		for _, ip := range status.TailscaleIPs {
			if addr, err := pair.Address(ip + ":8443"); err == nil {
				return addr, nil
			}
		}
	}
	return netip.AddrPort{}, offline
}

// Keep local sessions alive across tailnet changes. Only this loop owns the phone listener.
func managePhone(parent context.Context, dir string, h *service.Hub) (func(), error) {
	config, err := os.UserConfigDir()
	if err != nil {
		return nil, err
	}
	path := filepath.Join(dir, "phone.sock")
	if err := os.Remove(path); err != nil && !os.IsNotExist(err) {
		return nil, err
	}
	admin, err := net.ListenUnix("unix", &net.UnixAddr{Name: path, Net: "unix"})
	if err != nil {
		return nil, err
	}
	ctx, cancel := context.WithCancel(parent)
	done := make(chan struct{})
	go func() {
		defer close(done)
		var current netip.AddrPort
		var p *pair.Pair
		var stop func()
		defer func() {
			if stop != nil {
				stop()
			}
		}()
		refresh := func() error {
			addr, err := tailnet(ctx)
			if stop != nil && addr != current {
				stop()
				stop = nil
			}
			if err != nil {
				return err
			}
			if stop == nil {
				current = addr
				p, stop, err = listenPhone(ctx, config, addr, nil, h)
			}
			return err
		}
		var last string
		err := refresh()
		for ctx.Err() == nil {
			if err == nil {
				last = ""
			} else if last != err.Error() {
				last = err.Error()
				fmt.Fprintln(os.Stderr, "Warning:", last)
			}
			admin.SetDeadline(time.Now().Add(15 * time.Second))
			c, acceptErr := admin.Accept()
			if errors.Is(acceptErr, os.ErrDeadlineExceeded) {
				err = refresh()
				continue
			}
			if acceptErr != nil {
				return
			}
			c.SetDeadline(time.Now().Add(6 * time.Second))
			var cmd [1]byte
			if _, readErr := io.ReadFull(c, cmd[:]); readErr == nil {
				var result string
				err = refresh()
				commandErr := err
				if err == nil {
					switch cmd[0] {
					case 'p':
						result, commandErr = p.InviteQR()
					case 'r':
						commandErr = p.Close(true)
					default:
						commandErr = errors.New("unknown phone command")
					}
				}
				if commandErr != nil {
					fmt.Fprintln(c, commandErr)
				} else {
					fmt.Fprintln(c, "OK "+result)
				}
			}
			c.Close()
		}
	}()
	return func() { cancel(); admin.Close(); <-done }, nil
}

func phoneCommand(dir, cmd string) error {
	if _, err := tailnet(context.Background()); err != nil {
		return err
	}
	var tty *os.File
	if cmd == "pair" {
		var err error
		tty, err = os.OpenFile("/dev/tty", os.O_WRONLY, 0)
		if err != nil {
			return errors.New("run remote-pi pair in a private terminal")
		}
		defer tty.Close()
		if _, err := exec.LookPath("qrencode"); err != nil {
			return errors.New("install qrencode to display pairing codes")
		}
	}
	c, err := net.DialTimeout("unix", filepath.Join(dir, "phone.sock"), 3*time.Second)
	if err != nil {
		return errors.New("start the remote-pi user service first")
	}
	defer c.Close()
	c.SetDeadline(time.Now().Add(12 * time.Second))
	if _, err := c.Write([]byte(cmd[:1])); err != nil {
		return err
	}
	line, err := bufio.NewReader(c).ReadString('\n')
	if err != nil {
		return err
	}
	result, ok := strings.CutPrefix(strings.TrimSuffix(line, "\n"), "OK ")
	if !ok {
		return errors.New(result)
	}
	if cmd == "revoke" {
		fmt.Println("Phone access revoked.")
		return nil
	}
	fmt.Fprintln(tty, "Scan in Remote Pi within two minutes. The first scan grants access. Keep this code private.")
	return printQR(tty, result)
}

func printQR(out io.Writer, invite string) error {
	qr := exec.Command("qrencode", "-t", "ANSIUTF8", "-8")
	qr.Stdin = strings.NewReader(invite)
	qr.Stdout = out
	return qr.Run()
}
