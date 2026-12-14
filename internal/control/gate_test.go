package control

import (
	"sync"
	"testing"
)

func TestHandoff(t *testing.T) {
	var g Gate
	pc := g.Take()
	phone := g.Take()
	pc.Release()
	if err := phone.Dispatch(func() error { return nil }); err != nil {
		t.Fatal(err)
	}
	back := g.Take()
	back.Release()
	for _, lease := range []*Lease{nil, pc, phone, back} {
		if err := lease.Dispatch(func() error { t.Fatal("stale input"); return nil }); err != ErrReadOnly {
			t.Fatalf("want read-only, got %v", err)
		}
	}
}

func TestSimultaneousTakeover(t *testing.T) {
	var g Gate
	var requests sync.WaitGroup
	var done sync.WaitGroup
	var sent int
	ready := make(chan struct{})
	for range 32 {
		requests.Add(1)
		done.Add(1)
		go func() {
			defer done.Done()
			lease := g.Take()
			requests.Done()
			<-ready
			lease.Dispatch(func() error { sent++; return nil })
		}()
	}
	requests.Wait()
	close(ready)
	done.Wait()
	if sent != 1 {
		t.Fatal("expected one controller")
	}
}
