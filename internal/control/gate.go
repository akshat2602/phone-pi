package control

import (
	"errors"
	"sync"
)

var ErrReadOnly = errors.New("this session is read-only")

// Gate serializes handoff and dispatch for one Pi process.
type Gate struct {
	mu      sync.Mutex
	current *Lease
}

// A lease stays on the service. Never accept one from the wire.
type Lease struct {
	gate *Gate
}

func (g *Gate) Take() *Lease {
	g.mu.Lock()
	defer g.mu.Unlock()
	g.current = &Lease{gate: g}
	return g.current
}

func (l *Lease) Release() {
	g := l.gate
	g.mu.Lock()
	defer g.mu.Unlock()
	if g.current == l {
		g.current = nil
	}
}

// Dispatch must only enqueue or write input, not wait for Pi to answer.
func (l *Lease) Dispatch(send func() error) error {
	if l == nil || l.gate == nil {
		return ErrReadOnly
	}
	g := l.gate
	g.mu.Lock()
	defer g.mu.Unlock()
	if g.current != l {
		return ErrReadOnly
	}
	return send()
}
