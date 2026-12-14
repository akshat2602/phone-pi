package client

import (
	"bufio"
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net"
	"os"
	"os/signal"
	"strconv"
	"sync"
	"sync/atomic"
	"text/tabwriter"
	"time"

	"golang.org/x/sys/unix"
	"golang.org/x/term"

	"remote-pi/internal/wire"
)

// Run owns conn and uses the local terminal until the session exits or detaches.
func Run(conn net.Conn, request wire.Request) error {
	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, unix.SIGHUP,
		unix.SIGTERM, unix.SIGQUIT, unix.SIGTSTP, unix.SIGPIPE)
	defer stop()
	return run(ctx, conn, request, os.Stdin, os.Stdout, os.Stderr)
}

func run(ctx context.Context, conn net.Conn, request wire.Request, stdin *os.File, out, status io.Writer) (err error) {
	defer conn.Close()
	stop := context.AfterFunc(ctx, func() { conn.Close() })
	defer stop()
	defer func() {
		if ctx.Err() != nil {
			err = ctx.Err()
		}
	}()

	switch request.Op {
	case wire.List, wire.Start, wire.Resume, wire.Watch:
	default:
		return fmt.Errorf("invalid initial action %q", request.Op)
	}
	request.Version, request.ID = wire.Version, 1
	if err := request.Validate(true); err != nil {
		return err
	}
	encoder := json.NewEncoder(conn)
	if err := encoder.Encode(request); err != nil {
		return err
	}

	scanner := bufio.NewScanner(conn)
	scanner.Buffer(nil, wire.MaxRequest)
	scanner.Split(func(data []byte, atEOF bool) (int, []byte, error) {
		if i := bytes.IndexByte(data, '\n'); i >= 0 {
			return i + 1, data[:i], nil
		}
		if atEOF && len(data) != 0 {
			return 0, nil, io.ErrUnexpectedEOF
		}
		return 0, nil, nil
	})
	frame, err := readFrame(scanner)
	if err != nil {
		return err
	}
	if frame.Type == "error" {
		return frameError(frame)
	}
	if request.Op == wire.List {
		if frame.Type != "sessions" || frame.ID != request.ID {
			return errors.New("expected a session list for request 1")
		}
		return printSessions(out, frame.Sessions)
	}
	if frame.Type != "snapshot" || frame.Session == nil || frame.Session.ID == "" {
		return errors.New("expected a session snapshot")
	}
	if request.Op == wire.Watch && frame.Control {
		return errors.New("watch must start without control")
	}
	return attach(ctx, conn, encoder, scanner, stdin, out, status, frame)
}

func printSessions(out io.Writer, sessions []wire.Session) error {
	table := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	fmt.Fprintln(table, "ID\tNAME\tCWD\tSTATUS")
	for _, session := range sessions {
		status := "saved"
		if session.Live {
			status = "live"
			if session.Busy {
				status = "busy"
			}
		}
		fmt.Fprintf(table, "%s\t%s\t%s\t%s\n", strconv.QuoteToGraphic(session.ID),
			strconv.QuoteToGraphic(session.Name), strconv.QuoteToGraphic(session.CWD), status)
	}
	return table.Flush()
}

func readFrame(scanner *bufio.Scanner) (frame wire.Frame, err error) {
	if scanner.Scan() {
		err = json.Unmarshal(scanner.Bytes(), &frame)
		return frame, err
	}
	if err = scanner.Err(); err != nil {
		return frame, err
	}
	return frame, io.EOF
}

func frameError(frame wire.Frame) error {
	return fmt.Errorf("request %d: %s", frame.ID, strconv.QuoteToGraphic(frame.Error))
}

type lease struct {
	session string
	epoch   uint64
	control bool
}

var errDetached = errors.New("detached")

func attach(ctx context.Context, conn net.Conn, encoder *json.Encoder, scanner *bufio.Scanner,
	stdin *os.File, out, status io.Writer, snapshot wire.Frame) (err error) {
	input, err := openInput(stdin)
	if err != nil {
		return err
	}
	fd := int(input.Fd())
	terminal, err := term.MakeRaw(fd)
	if err != nil && !errors.Is(err, unix.ENOTTY) {
		input.Close()
		return err
	}
	ctx, cancel := context.WithCancelCause(ctx)
	restore := sync.OnceValue(func() error {
		if terminal != nil {
			return term.Restore(fd, terminal)
		}
		return nil
	})
	stopRestore := context.AfterFunc(ctx, func() { restore() })
	var readerDone, writerDone chan struct{}
	defer func() {
		stopRestore()
		cancel(nil)
		conn.Close()
		err = errors.Join(err, restore())
		input.Close()
		if readerDone != nil {
			<-writerDone
			<-readerDone
		}
	}()

	var current atomic.Pointer[lease]
	initial := &lease{snapshot.Session.ID, snapshot.Epoch, snapshot.Control}
	current.Store(initial)
	if _, err := out.Write(snapshot.Data); err != nil {
		return err
	}
	if err := showControl(status, initial.control); err != nil {
		return err
	}

	resizeSignal := make(chan os.Signal, 1)
	ttyFD := -1
	if terminal != nil {
		ttyFD = fd
		signal.Notify(resizeSignal, unix.SIGWINCH)
		defer signal.Stop(resizeSignal)
	}
	resize := make(chan struct{}, 1)
	batches := make(chan inputBatch)
	readerDone, writerDone = make(chan struct{}), make(chan struct{})
	go func() {
		defer close(readerDone)
		readInput(ctx, input, &current, batches)
	}()
	go func() {
		defer close(writerDone)
		cancel(writeInput(ctx, conn, encoder, ttyFD, &current, initial, batches, resize, resizeSignal))
		conn.Close()
	}()

	for {
		frame, err := readFrame(scanner)
		if err != nil {
			switch cause := context.Cause(ctx); {
			case errors.Is(cause, errDetached):
				return nil
			case cause != nil:
				return cause
			default:
				return err
			}
		}
		switch frame.Type {
		case "terminal":
			if _, err := out.Write(frame.Data); err != nil {
				return err
			}
		case "control":
			previous := current.Load()
			if frame.Session == nil || frame.Session.ID != previous.session {
				return errors.New("invalid control session")
			}
			next := &lease{previous.session, frame.Epoch, frame.Control}
			if next.epoch < previous.epoch || *next == *previous {
				continue
			}
			if terminal != nil && next.control {
				// Remove queued keys from before the grant.
				if err := unix.IoctlSetInt(fd, unix.TCFLSH, unix.TCIFLUSH); err != nil {
					return err
				}
			}
			current.Store(next)
			if next.control {
				select {
				case resize <- struct{}{}:
				default:
				}
			}
			if next.control != previous.control {
				if err := showControl(status, next.control); err != nil {
					return err
				}
			}
		case "error":
			if _, err := fmt.Fprintf(status, "\r\n%s\r\n", frameError(frame)); err != nil {
				return err
			}
		case "exit":
			return nil
		}
	}
}

func showControl(status io.Writer, control bool) error {
	if control {
		_, err := io.WriteString(status, "\r\nControl granted. Press Ctrl+] then d to detach.\r\n")
		return err
	}
	_, err := io.WriteString(status, "\r\nRead-only. Press Ctrl+] then t to take control or d to detach.\r\n")
	return err
}

func writeInput(ctx context.Context, conn net.Conn, encoder *json.Encoder, ttyFD int,
	current *atomic.Pointer[lease], initial *lease, batches <-chan inputBatch, resize <-chan struct{},
	resizeSignal <-chan os.Signal) error {
	id := uint64(1)
	send := func(owner *lease, request wire.Request) error {
		if owner != current.Load() || ctx.Err() != nil {
			return nil
		}
		id++
		request.Version, request.ID = wire.Version, id
		request.Session, request.Epoch = owner.session, owner.epoch
		if err := conn.SetWriteDeadline(time.Now().Add(5 * time.Second)); err != nil {
			return err
		}
		return encoder.Encode(request)
	}
	sendSize := func(owner *lease) error {
		if ttyFD < 0 || !owner.control {
			return nil
		}
		cols, rows, err := term.GetSize(ttyFD)
		if err != nil {
			return err
		}
		if cols == 0 || rows == 0 || cols > 1000 || rows > 1000 {
			return nil
		}
		return send(owner, wire.Request{Op: wire.Resize, Cols: uint16(cols), Rows: uint16(rows)})
	}
	if err := sendSize(initial); err != nil {
		return err
	}
	var parser keyParser
	var owner *lease
	for {
		select {
		case <-ctx.Done():
			return context.Cause(ctx)
		case <-resizeSignal:
			if err := sendSize(current.Load()); err != nil {
				return err
			}
		case <-resize:
			if err := sendSize(current.Load()); err != nil {
				return err
			}
		case batch, ok := <-batches:
			if !ok {
				batches = nil
				continue
			}
			if batch.err != nil {
				return batch.err
			}
			if batch.lease != current.Load() {
				continue
			}
			if batch.lease != owner {
				owner, parser = batch.lease, keyParser{}
			}
			if err := parser.write(batch.data, owner.control, func(request wire.Request) error {
				return send(owner, request)
			}); err != nil {
				return err
			}
		}
	}
}
