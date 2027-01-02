package main

import (
	"net/netip"
	"sync"
	"time"
)

// limiter counts refused requests per address. Accepted ones are never counted.
type limiter struct {
	max    int
	window time.Duration
	now    func() time.Time

	mu       sync.Mutex
	failures map[netip.Addr]*failures
}

type failures struct {
	count int
	since time.Time
}

func newLimiter(max int, window time.Duration) *limiter {
	return &limiter{max: max, window: window, now: time.Now, failures: map[netip.Addr]*failures{}}
}

func (l *limiter) blocked(address netip.Addr) bool {
	l.mu.Lock()
	defer l.mu.Unlock()
	f := l.failures[network(address)]
	return f != nil && f.count >= l.max && l.now().Sub(f.since) < l.window
}

func (l *limiter) fail(address netip.Addr) {
	l.mu.Lock()
	defer l.mu.Unlock()
	now := l.now()
	key := network(address)
	if f := l.failures[key]; f != nil && now.Sub(f.since) < l.window {
		f.count++
		return
	}
	l.failures[key] = &failures{1, now}
}

func (l *limiter) clean() {
	l.mu.Lock()
	defer l.mu.Unlock()
	for key, f := range l.failures {
		if l.now().Sub(f.since) >= l.window {
			delete(l.failures, key)
		}
	}
}

// network groups IPv6 addresses by /64: one home or server owns billions of them.
func network(address netip.Addr) netip.Addr {
	address = address.Unmap().WithZone("")
	if address.Is6() {
		prefix, _ := address.Prefix(64)
		return prefix.Addr()
	}
	return address
}
