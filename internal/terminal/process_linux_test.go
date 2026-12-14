package terminal

import (
	"bufio"
	"bytes"
	"errors"
	"fmt"
	"io"
	"net"
	"os"
	"os/exec"
	"path/filepath"
	"syscall"
	"testing"
	"time"
	"unsafe"

	"github.com/creack/pty"
)

func TestStartExchange(t *testing.T) {
	lock, err := os.CreateTemp(t.TempDir(), "lock")
	if err != nil {
		t.Fatal(err)
	}
	defer lock.Close()
	if _, err := lock.WriteString("lock"); err != nil {
		t.Fatal(err)
	}
	if err := syscall.Flock(int(lock.Fd()), syscall.LOCK_EX|syscall.LOCK_NB); err != nil {
		t.Fatal(err)
	}
	p, _, wait := startProcessFixture(t, "exchange", lock)
	if err := lock.Close(); err != nil {
		t.Fatal(err)
	}
	contender, err := os.Open(lock.Name())
	if err != nil {
		t.Fatal(err)
	}
	defer contender.Close()
	if err := syscall.Flock(int(contender.Fd()), syscall.LOCK_EX|syscall.LOCK_NB); !errors.Is(err, syscall.EWOULDBLOCK) {
		t.Fatalf("lock during child run: %v", err)
	}

	expectProcessBytes(t, p.Terminal, []byte("120x40\r\n"))
	if err := p.Resize(96, 30); err != nil {
		t.Fatal(err)
	}
	if err := p.WriteInput([]byte("keys\n")); err != nil {
		t.Fatal(err)
	}
	expectProcessBytes(t, p.Terminal, []byte("keys\r\n96x30 keys\r\n"))

	payload := processFixturePayload()
	if err := p.WriteBridge(payload); err != nil {
		t.Fatal(err)
	}
	if err := p.WriteBridge([]byte("!")); err != nil {
		t.Fatal(err)
	}
	expectProcessBytes(t, p.Bridge, append(payload, '!'))
	if err := p.WriteBridge([]byte("q")); err != nil {
		t.Fatal(err)
	}
	if err := wait(); err != nil {
		t.Fatal(err)
	}
	if err := syscall.Flock(int(contender.Fd()), syscall.LOCK_EX|syscall.LOCK_NB); err != nil {
		t.Fatalf("lock after child exit: %v", err)
	}
}

func TestDrainAfterExit(t *testing.T) {
	p, err := Start(exec.Command("sh", "-c", "printf final >&3; printf done"), nil)
	if err != nil {
		t.Fatal(err)
	}
	if err := p.Wait(func() {
		expectProcessBytes(t, p.Bridge, []byte("final"))
		expectProcessBytes(t, p.Terminal, []byte("done"))
	}); err != nil {
		t.Fatal(err)
	}
}

func TestStartFailure(t *testing.T) {
	cmd := exec.Command(filepath.Join(t.TempDir(), "missing"))
	p, err := Start(cmd, nil)
	if p != nil || !errors.Is(err, os.ErrNotExist) || cmd.Process != nil {
		t.Fatalf("Start returned %v, %v with child %v", p, err, cmd.Process)
	}
}

func TestProcessWriteDeadline(t *testing.T) {
	for name, write := range map[string]func(*Process, []byte) error{
		"WriteInput":  (*Process).WriteInput,
		"WriteBridge": (*Process).WriteBridge,
	} {
		t.Run(name, func(t *testing.T) {
			t.Parallel()
			p, _, _ := startProcessFixture(t, "blocked", nil)
			expectProcessBytes(t, p.Bridge, []byte("ready"))
			result := make(chan error, 1)
			go func() { result <- write(p, make([]byte, 4<<20)) }()
			select {
			case err := <-result:
				if !errors.Is(err, os.ErrDeadlineExceeded) {
					t.Fatalf("blocked write: %v", err)
				}
			case <-time.After(1500 * time.Millisecond):
				t.Fatal("blocked write exceeded the deadline")
			}
		})
	}
}

func TestProcessStopAndWait(t *testing.T) {
	p, cmd, wait := startProcessFixture(t, "blocked", nil)
	expectProcessBytes(t, p.Bridge, []byte("ready"))
	terminalDone := make(chan error, 1)
	bridgeDone := make(chan error, 1)
	go func() { _, err := io.Copy(io.Discard, p.Terminal); terminalDone <- err }()
	go func() { _, err := io.Copy(io.Discard, p.Bridge); bridgeDone <- err }()
	if err := p.Stop(); err != nil {
		t.Fatal(err)
	}
	var exit *exec.ExitError
	if err := wait(); !errors.As(err, &exit) || exit.Sys().(syscall.WaitStatus).Signal() != syscall.SIGKILL {
		t.Fatalf("Wait after Stop: %v", err)
	}
	if _, err := syscall.Wait4(cmd.Process.Pid, nil, syscall.WNOHANG, nil); !errors.Is(err, syscall.ECHILD) {
		t.Fatalf("child not reaped: %v", err)
	}
	if err := p.Stop(); err != nil {
		t.Fatal(err)
	}
	select {
	case err := <-terminalDone:
		if !errors.Is(err, os.ErrClosed) && !errors.Is(err, syscall.EIO) {
			t.Fatalf("terminal read: %v", err)
		}
	case <-time.After(time.Second):
		t.Fatal("terminal reader did not stop")
	}
	select {
	case err := <-bridgeDone:
		if err != nil && !errors.Is(err, net.ErrClosed) {
			t.Fatalf("bridge read: %v", err)
		}
	case <-time.After(time.Second):
		t.Fatal("bridge reader did not stop")
	}
	if _, err := p.Terminal.Stat(); !errors.Is(err, os.ErrClosed) {
		t.Fatalf("terminal still open: %v", err)
	}
	if p.WriteInput([]byte("x")) == nil {
		t.Fatal("write to closed terminal succeeded")
	}
	if err := p.WriteBridge([]byte("x")); !errors.Is(err, net.ErrClosed) {
		t.Fatalf("bridge still open: %v", err)
	}
}

func startProcessFixture(t *testing.T, mode string, lock *os.File) (*Process, *exec.Cmd, func() error) {
	t.Helper()
	cmd := exec.Command(os.Args[0], "-test.run=^TestProcessFixture$", "--", mode)
	cmd.Env = append(os.Environ(), "GORACE=atexit_sleep_ms=0")
	p, err := Start(cmd, lock)
	if err != nil {
		t.Fatal(err)
	}
	var waitErr error
	done := make(chan struct{})
	go func() {
		waitErr = p.Wait(nil)
		close(done)
	}()
	wait := func() error {
		t.Helper()
		select {
		case <-done:
			return waitErr
		case <-time.After(3 * time.Second):
			t.Fatal("Wait did not return")
			return nil
		}
	}
	t.Cleanup(func() {
		if err := p.Stop(); err != nil {
			t.Error(err)
		}
		wait()
	})
	deadline := time.Now().Add(3 * time.Second)
	if err := p.Terminal.SetReadDeadline(deadline); err != nil {
		t.Fatal(err)
	}
	if err := p.Bridge.SetReadDeadline(deadline); err != nil {
		t.Fatal(err)
	}
	return p, cmd, wait
}

func expectProcessBytes(t *testing.T, r io.Reader, want []byte) {
	t.Helper()
	got := make([]byte, len(want))
	n, err := io.ReadFull(r, got)
	if err != nil || !bytes.Equal(got, want) {
		t.Fatalf("read %d of %d bytes: %.60q, want %.60q: %v", n, len(want), got[:n], want, err)
	}
}

func processFixturePayload() []byte {
	return bytes.Repeat([]byte{0, '\n', '\r', 0xff}, 1<<17)
}

func TestProcessFixture(t *testing.T) {
	if len(os.Args) != 4 || os.Args[2] != "--" {
		return
	}
	bridge := os.NewFile(3, "bridge")
	defer bridge.Close()
	switch os.Args[3] {
	case "exchange":
		lock := os.NewFile(4, "lock")
		defer lock.Close()
		got := make([]byte, 4)
		if _, err := lock.ReadAt(got, 0); err != nil || string(got) != "lock" {
			t.Fatal("missing inherited lock")
		}
		tty, err := os.Open("/dev/tty")
		if err != nil {
			t.Fatal(err)
		}
		defer tty.Close()
		size, err := pty.GetsizeFull(tty)
		if err != nil {
			t.Fatal(err)
		}
		fmt.Printf("%dx%d\n", size.Cols, size.Rows)
		line, err := bufio.NewReader(os.Stdin).ReadString('\n')
		if err != nil {
			t.Fatal(err)
		}
		size, err = pty.GetsizeFull(tty)
		if err != nil {
			t.Fatal(err)
		}
		fmt.Printf("%dx%d %s", size.Cols, size.Rows, line)
		payload := append(processFixturePayload(), '!')
		expectProcessBytes(t, bridge, payload)
		if _, err := bridge.Write(payload); err != nil {
			t.Fatal(err)
		}
		expectProcessBytes(t, bridge, []byte("q"))
	case "blocked":
		var term syscall.Termios
		if _, _, errno := syscall.Syscall(syscall.SYS_IOCTL, 0, syscall.TCGETS, uintptr(unsafe.Pointer(&term))); errno != 0 {
			t.Fatal(errno)
		}
		term.Lflag &^= syscall.ICANON | syscall.ECHO
		if _, _, errno := syscall.Syscall(syscall.SYS_IOCTL, 0, syscall.TCSETS, uintptr(unsafe.Pointer(&term))); errno != 0 {
			t.Fatal(errno)
		}
		if _, err := bridge.WriteString("ready"); err != nil {
			t.Fatal(err)
		}
		time.Sleep(10 * time.Second)
	default:
		t.Fatal("unknown fixture mode")
	}
}
