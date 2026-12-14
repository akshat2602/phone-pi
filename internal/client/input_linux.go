package client

import (
	"context"
	"fmt"
	"os"
	"sync/atomic"

	"golang.org/x/sys/unix"

	"remote-pi/internal/wire"
)

func openInput(stdin *os.File) (input *os.File, err error) {
	// A separate file description lets Close stop a read without changing stdin flags.
	raw, err := stdin.SyscallConn()
	if err != nil {
		return nil, err
	}
	if controlErr := raw.Control(func(fd uintptr) {
		input, err = os.OpenFile(fmt.Sprintf("/proc/self/fd/%d", fd), os.O_RDONLY|unix.O_NONBLOCK|unix.O_NOCTTY, 0)
		if err == nil {
			if offset, seekErr := unix.Seek(int(fd), 0, 1); seekErr == nil && offset != 0 {
				_, err = input.Seek(offset, 0)
			}
			if err != nil {
				input.Close()
			}
		}
	}); controlErr != nil {
		return nil, controlErr
	}
	return input, err
}

type inputBatch struct {
	data  []byte
	lease *lease
	err   error
}

func readInput(ctx context.Context, file *os.File, current *atomic.Pointer[lease], batches chan<- inputBatch) {
	defer close(batches)
	raw, err := file.SyscallConn()
	for {
		var batch inputBatch
		if err != nil {
			batch.err = err
		} else {
			data := make([]byte, 4096)
			var n int
			readErr := raw.Read(func(fd uintptr) bool {
				// Use the lease at the actual read, not the lease when the descriptor first waits.
				for {
					batch.lease = current.Load()
					n, batch.err = unix.Read(int(fd), data)
					if batch.err != unix.EINTR {
						return batch.err != unix.EAGAIN
					}
				}
			})
			if readErr != nil {
				batch.err = readErr
			}
			if batch.err == nil {
				if n == 0 {
					return
				}
				batch.data = data[:n]
			}
		}
		select {
		case batches <- batch:
		case <-ctx.Done():
			return
		}
		if batch.err != nil {
			return
		}
	}
}

type keyParser struct {
	escape bool
	paste  bool
	match  int
}

func (p *keyParser) write(data []byte, control bool, send func(wire.Request) error) error {
	const prefix = 0x1d // Ctrl+]
	keys := make([]byte, 0, len(data)+1)
	flush := func() error {
		if !control || len(keys) == 0 {
			return nil
		}
		err := send(wire.Request{Op: wire.Keys, Data: keys})
		keys = keys[:0]
		return err
	}
	for _, b := range data {
		if p.escape {
			p.escape = false
			switch b {
			case 't', 'd':
				if err := flush(); err != nil {
					return err
				}
				if b == 't' {
					if err := send(wire.Request{Op: wire.Take}); err != nil {
						return err
					}
					continue
				}
				if control {
					if err := send(wire.Request{Op: wire.Release}); err != nil {
						return err
					}
				}
				return errDetached
			case prefix:
				keys = append(keys, prefix)
				continue
			default:
				keys = append(keys, prefix)
			}
		} else if b == prefix && !p.paste {
			p.escape = true
			p.match = 0
			continue
		}
		marker := "\x1b[200~"
		if p.paste {
			marker = "\x1b[201~"
		}
		if b == marker[p.match] {
			p.match++
			if p.match == len(marker) {
				p.paste = !p.paste
				p.match = 0
			}
		} else {
			p.match = 0
			if b == marker[0] {
				p.match = 1
			}
		}
		keys = append(keys, b)
	}
	return flush()
}
