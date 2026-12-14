package terminal

import (
	"errors"
	"io"
	"net"
	"os"
	"os/exec"
	"syscall"
	"time"
	"unsafe"

	"github.com/creack/pty"
)

// Process owns a PTY master and a Unix stream connection to the command.
// Read from Terminal and Bridge. Use the write methods for output to the command.
// Treat EOF, Linux PTY EIO, and close errors as end of stream.
type Process struct {
	Terminal *os.File
	Bridge   net.Conn
	cmd      *exec.Cmd
}

// Start starts a command with a 120-column, 40-row controlling PTY on standard I/O.
// Leave the command's standard I/O and ExtraFiles unset. The command gets the bridge on fd 3.
// If lock is non-nil, the command inherits it on fd 4. The caller still owns its file.
func Start(cmd *exec.Cmd, lock *os.File) (_ *Process, err error) {
	if cmd.Stdin != nil || cmd.Stdout != nil || cmd.Stderr != nil || len(cmd.ExtraFiles) != 0 {
		return nil, errors.New("terminal: command already has I/O files")
	}
	attrs := syscall.SysProcAttr{}
	if cmd.SysProcAttr != nil {
		attrs = *cmd.SysProcAttr
	}
	if attrs.Pdeathsig != 0 {
		return nil, errors.New("terminal: parent death signal follows the Go thread")
	}
	attrs.Setsid, attrs.Setctty, attrs.Ctty = true, true, 0

	master, slave, err := pty.Open()
	if err != nil {
		return nil, err
	}
	defer master.Close()
	defer slave.Close()
	if err := pty.Setsize(master, &pty.Winsize{Cols: 120, Rows: 40}); err != nil {
		return nil, err
	}

	// creack/pty calls Fd, which changes the original file to blocking mode.
	fd, _, errno := syscall.Syscall(syscall.SYS_FCNTL, master.Fd(), syscall.F_DUPFD_CLOEXEC, 0)
	if errno != 0 {
		return nil, errno
	}
	if err := syscall.SetNonblock(int(fd), true); err != nil {
		syscall.Close(int(fd))
		return nil, err
	}
	terminal := os.NewFile(fd, master.Name())
	defer func() {
		if err != nil {
			terminal.Close()
		}
	}()

	fds, err := syscall.Socketpair(syscall.AF_UNIX, syscall.SOCK_STREAM|syscall.SOCK_CLOEXEC, 0)
	if err != nil {
		return nil, err
	}
	parent := os.NewFile(uintptr(fds[0]), "bridge-parent")
	defer parent.Close()
	child := os.NewFile(uintptr(fds[1]), "bridge-child")
	defer child.Close()
	bridge, err := net.FileConn(parent)
	if err != nil {
		return nil, err
	}
	defer func() {
		if err != nil {
			bridge.Close()
		}
	}()

	cmd.Stdin, cmd.Stdout, cmd.Stderr = slave, slave, slave
	cmd.SysProcAttr = &attrs
	cmd.ExtraFiles = []*os.File{child}
	if lock != nil {
		cmd.ExtraFiles = append(cmd.ExtraFiles, lock)
	}
	err = cmd.Start()
	cmd.ExtraFiles = nil
	if err != nil {
		return nil, err
	}
	return &Process{Terminal: terminal, Bridge: bridge, cmd: cmd}, nil
}

// Resize sets the PTY size in columns and rows.
func (p *Process) Resize(cols, rows uint16) error {
	raw, err := p.Terminal.SyscallConn()
	if err != nil {
		return err
	}
	size := pty.Winsize{Cols: cols, Rows: rows}
	var errno syscall.Errno
	if err := raw.Control(func(fd uintptr) {
		_, _, errno = syscall.Syscall(syscall.SYS_IOCTL, fd, syscall.TIOCSWINSZ, uintptr(unsafe.Pointer(&size)))
	}); err != nil {
		return err
	}
	if errno != 0 {
		return errno
	}
	return nil
}

// WriteInput sends data to the PTY. Serialize calls to WriteInput.
// An error can occur after the command receives part of data.
func (p *Process) WriteInput(data []byte) error {
	return write(p.Terminal, data)
}

// WriteBridge sends data without a delimiter. Serialize calls to WriteBridge.
// An error can occur after the command receives part of data.
func (p *Process) WriteBridge(data []byte) error {
	return write(p.Bridge, data)
}

func write(dst interface {
	io.Writer
	SetWriteDeadline(time.Time) error
}, data []byte) error {
	if err := dst.SetWriteDeadline(time.Now().Add(time.Second)); err != nil {
		return err
	}
	// Both streams write all bytes or return an error.
	_, err := dst.Write(data)
	return err
}

// Wait reaps the process once. Let readers drain final events before closing both streams.
func (p *Process) Wait(drain func()) error {
	err := p.cmd.Wait()
	if drain != nil {
		// A descendant can keep the descriptors open after Pi exits.
		timer := time.AfterFunc(time.Second, func() {
			p.Terminal.Close()
			p.Bridge.Close()
		})
		drain()
		timer.Stop()
	}
	p.Terminal.Close()
	p.Bridge.Close()
	return err
}

// Stop kills the command. Wait still needs to reap it and close the streams.
// Stop succeeds if the command already exited.
func (p *Process) Stop() error {
	err := p.cmd.Process.Kill()
	if errors.Is(err, os.ErrProcessDone) {
		return nil
	}
	return err
}
