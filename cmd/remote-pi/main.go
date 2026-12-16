package main

import (
	"context"
	"errors"
	"flag"
	"fmt"
	"net"
	"os"
	"os/signal"
	"path/filepath"
	"syscall"

	"remote-pi/internal/client"
	"remote-pi/internal/service"
	"remote-pi/internal/wire"
)

func main() {
	if err := run(os.Args[1:]); err != nil {
		fmt.Fprintln(os.Stderr, err)
		os.Exit(1)
	}
}

func run(args []string) error {
	root := os.Getenv("XDG_RUNTIME_DIR")
	if !filepath.IsAbs(root) {
		return errors.New("set XDG_RUNTIME_DIR to your private runtime directory")
	}
	dir := filepath.Join(root, "remote-pi")
	if err := os.Mkdir(dir, 0700); err != nil && !errors.Is(err, os.ErrExist) {
		return err
	}
	info, err := os.Lstat(dir)
	if err != nil {
		return err
	}
	if !info.IsDir() || info.Mode().Perm()&0077 != 0 || info.Sys().(*syscall.Stat_t).Uid != uint32(os.Getuid()) {
		return errors.New("unsafe runtime directory")
	}
	path := filepath.Join(dir, "control.sock")
	if len(args) > 0 && args[0] == "serve" {
		flags := flag.NewFlagSet("serve", flag.ContinueOnError)
		phone := flags.String("phone", "", "Tailscale IPv4 address and port for phone access")
		if err := flags.Parse(args[1:]); err != nil {
			return err
		}
		roots, err := sessionRoots(flags.Args())
		if err != nil {
			return err
		}
		ctx, cancel := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
		defer cancel()
		return serve(ctx, dir, path, roots, *phone)
	}
	if len(args) == 1 {
		switch args[0] {
		case "pair", "revoke":
			return phoneCommand(dir, args[0])
		case "check-tailnet":
			_, err := tailnet(context.Background())
			return err
		case "list":
			if _, err := tailnet(context.Background()); err != nil {
				return err
			}
		}
	}
	r, err := request(args)
	if err != nil {
		return err
	}
	c, err := net.Dial("unix", path)
	if err != nil {
		return fmt.Errorf("start remote-pi serve first: %w", err)
	}
	defer c.Close()
	return client.Run(c, r)
}

func request(args []string) (wire.Request, error) {
	var r wire.Request
	switch {
	case len(args) == 0 || len(args) == 1 && args[0] == "new":
		cwd, err := os.Getwd()
		if err != nil {
			return r, err
		}
		r.Op, r.CWD = wire.Start, cwd
	case len(args) == 1 && args[0] == "list":
		r.Op = wire.List
	case len(args) == 2 && args[0] == "attach":
		r.Op, r.Session = wire.Watch, args[1]
	case len(args) == 2 && args[0] == "resume":
		r.Op, r.Session = wire.Resume, args[1]
	default:
		return r, errors.New("usage: remote-pi [serve [--phone IP:port] [session-dir ...] | pair | revoke | new | list | attach ID | resume ID]")
	}
	return r, nil
}

func sessionRoots(extra []string) ([]string, error) {
	dir := os.Getenv("PI_CODING_AGENT_DIR")
	if dir == "" {
		home, err := os.UserHomeDir()
		if err != nil {
			return nil, err
		}
		dir = filepath.Join(home, ".pi", "agent")
	}
	roots := append([]string{filepath.Join(dir, "sessions")}, extra...)
	for i, path := range roots {
		abs, err := filepath.Abs(path)
		if err != nil {
			return nil, err
		}
		roots[i] = abs
	}
	return roots, nil
}

func serve(ctx context.Context, dir, path string, roots []string, phone string) error {
	lock, err := os.OpenFile(filepath.Join(dir, "lock"), os.O_RDWR|os.O_CREATE, 0600)
	if err != nil {
		return err
	}
	defer lock.Close()
	if err := syscall.Flock(int(lock.Fd()), syscall.LOCK_EX|syscall.LOCK_NB); err != nil {
		return fmt.Errorf("cannot claim service lock: %w", err)
	}
	if err := os.Remove(path); err != nil && !errors.Is(err, os.ErrNotExist) {
		return err
	}
	listener, err := net.Listen("unix", path)
	if err != nil {
		return err
	}
	defer listener.Close()
	h, err := service.New(dir, lock, roots)
	if err != nil {
		return err
	}
	defer h.Close()
	if phone == "auto" {
		stop, err := managePhone(ctx, dir, h)
		if err != nil {
			return err
		}
		defer stop()
	} else if phone != "" {
		closePhone, err := startPhone(ctx, phone, h)
		if err != nil {
			return err
		}
		defer closePhone()
	}
	stop := context.AfterFunc(ctx, func() { listener.Close() })
	defer stop()
	for {
		c, err := listener.Accept()
		if err != nil {
			if ctx.Err() != nil {
				return nil
			}
			return err
		}
		go h.Serve(c, true)
	}
}
