package history

import (
	"bufio"
	"cmp"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"io/fs"
	"maps"
	"os"
	"path/filepath"
	"slices"
	"strings"
	"syscall"
	"time"
)

const maxRecordBytes = 1 << 20

// Saved contains the metadata of one Pi session file.
type Saved struct {
	ID, Path, CWD, Name string
	Updated             int64 // Unix milliseconds, in Pi activity order.
}

// List reads saved Pi sessions under the supplied absolute directories, newest first.
// It skips missing roots, symbolic links, and invalid files.
func List(roots ...string) ([]Saved, error) {
	byPath := make(map[string]Saved)
	reader := bufio.NewReaderSize(nil, maxRecordBytes+1)
	for _, root := range roots {
		if !filepath.IsAbs(root) {
			return nil, errors.New("session root must be absolute")
		}
		root = filepath.Clean(root)
		dir, err := openDir(root)
		if skipDir(err) {
			continue
		}
		if err != nil {
			return nil, fmt.Errorf("cannot open session root: %w", err)
		}
		err = listDir(dir, reader, byPath)
		dir.Close()
		if err != nil {
			return nil, fmt.Errorf("cannot read session directory: %w", err)
		}
	}
	sessions := slices.Collect(maps.Values(byPath))
	slices.SortFunc(sessions, func(a, b Saved) int {
		return cmp.Or(cmp.Compare(b.Updated, a.Updated), cmp.Compare(a.Path, b.Path))
	})
	return sessions, nil
}

func openDir(path string) (*os.File, error) {
	dir, err := os.Open("/")
	if err != nil {
		return nil, err
	}
	for name := range strings.SplitSeq(strings.TrimPrefix(path, "/"), "/") {
		if name == "" {
			continue
		}
		next, err := openAt(dir, filepath.Join(dir.Name(), name), syscall.O_DIRECTORY)
		dir.Close()
		if err != nil {
			return nil, err
		}
		dir = next
	}
	return dir, nil
}

// Use directory descriptors so a path change cannot redirect the scan through a link.
func openAt(dir *os.File, path string, flags int) (*os.File, error) {
	fd, err := syscall.Openat(int(dir.Fd()), filepath.Base(path), flags|syscall.O_RDONLY|syscall.O_CLOEXEC|syscall.O_NOFOLLOW|syscall.O_NONBLOCK, 0)
	if err != nil {
		return nil, err
	}
	return os.NewFile(uintptr(fd), path), nil
}

func skipDir(err error) bool {
	return errors.Is(err, fs.ErrNotExist) || errors.Is(err, syscall.ENOTDIR)
}

func listDir(dir *os.File, reader *bufio.Reader, byPath map[string]Saved) error {
	for {
		entries, err := dir.ReadDir(64)
		if err == io.EOF || errors.Is(err, fs.ErrNotExist) {
			return nil
		}
		if err != nil {
			var pathErr *fs.PathError
			if errors.As(err, &pathErr) {
				return pathErr.Err
			}
			return err
		}
		for _, entry := range entries {
			child := filepath.Join(dir.Name(), entry.Name())
			if entry.IsDir() {
				next, err := openAt(dir, child, syscall.O_DIRECTORY)
				if skipDir(err) {
					continue
				}
				if err != nil {
					return err
				}
				err = listDir(next, reader, byPath)
				next.Close()
				if err != nil {
					return err
				}
			} else if entry.Type().IsRegular() && filepath.Ext(child) == ".jsonl" {
				if _, seen := byPath[child]; seen {
					continue
				}
				file, err := openAt(dir, child, 0)
				if err != nil {
					continue
				}
				session, ok := readSaved(file, reader)
				file.Close()
				if ok {
					session.Path = child
					byPath[child] = session
				}
			}
		}
	}
}

func readSaved(file *os.File, reader *bufio.Reader) (Saved, bool) {
	info, err := file.Stat()
	if err != nil || !info.Mode().IsRegular() {
		return Saved{}, false
	}
	// An append cannot extend the scan past the size from Stat.
	reader.Reset(io.LimitReader(file, info.Size()))
	line, err := reader.ReadSlice('\n')
	var header struct {
		Type, ID, CWD, Timestamp string
	}
	if (err != nil && err != io.EOF) || json.Unmarshal(line, &header) != nil || header.Type != "session" || strings.TrimSpace(header.ID) == "" {
		return Saved{}, false
	}
	session := Saved{ID: header.ID, CWD: header.CWD, Updated: info.ModTime().UnixMilli()}
	if stamp, err := time.Parse(time.RFC3339Nano, header.Timestamp); err == nil {
		session.Updated = stamp.UnixMilli()
	}
	var activity int64
	for err != io.EOF {
		line, err = reader.ReadSlice('\n')
		// shortcut: skip records over 1 MiB, use a streaming parser if they must supply metadata.
		for err == bufio.ErrBufferFull {
			line = nil
			_, err = reader.ReadSlice('\n')
		}
		if err != nil && err != io.EOF {
			return Saved{}, false
		}
		var entry struct {
			Type, Name, Timestamp string
			Message               struct {
				Role      string
				Timestamp *int64
			}
		}
		if len(line) == 0 || json.Unmarshal(line, &entry) != nil {
			continue
		}
		switch entry.Type {
		case "session_info":
			session.Name = strings.TrimSpace(entry.Name)
		case "message":
			if entry.Message.Role != "user" && entry.Message.Role != "assistant" {
				continue
			}
			if entry.Message.Timestamp != nil {
				activity = max(activity, *entry.Message.Timestamp)
			} else if stamp, err := time.Parse(time.RFC3339Nano, entry.Timestamp); err == nil {
				activity = max(activity, stamp.UnixMilli())
			}
		}
	}
	if activity > 0 {
		session.Updated = activity
	}
	return session, true
}
