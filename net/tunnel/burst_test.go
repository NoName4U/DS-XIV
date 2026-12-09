package tunnel

import (
	"net"
	"sync/atomic"
	"testing"
	"time"
)

// A keyframe arrives as a burst of hundreds of packets at once. The relay's local socket must hold the whole
// burst while it forwards, or packets drop (that's what shows as smeared, broken video).
func TestUDPBurstThroughRelay(t *testing.T) {
	// "stream server" that answers each request with a burst
	const burst, size = 600, 1200
	srv, err := net.ListenUDP("udp", &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1)})
	if err != nil {
		t.Fatal(err)
	}
	defer srv.Close()
	go func() {
		b := make([]byte, 2048)
		pkt := make([]byte, size)
		for {
			_, from, err := srv.ReadFromUDP(b)
			if err != nil {
				return
			}
			for i := 0; i < burst; i++ {
				srv.WriteToUDP(pkt, from)
			}
		}
	}()
	// the relay's tailnet side, played by a slow reader (like encrypting into the tunnel)
	outside, err := net.ListenUDP("udp", &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1)})
	if err != nil {
		t.Fatal(err)
	}
	defer outside.Close()
	pcSide, err := net.ListenUDP("udp", &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1)})
	if err != nil {
		t.Fatal(err)
	}
	defer pcSide.Close()
	go relayUDPToLocal(&slowConn{pcSide}, nil, srv.LocalAddr().(*net.UDPAddr), nil, nil, func(s string) { t.Log(s) })

	outside.WriteToUDP([]byte("go"), pcSide.LocalAddr().(*net.UDPAddr))
	got := 0
	b := make([]byte, 2048)
	for {
		outside.SetReadDeadline(time.Now().Add(2 * time.Second))
		if _, _, err := outside.ReadFromUDP(b); err != nil {
			break
		}
		got++
	}
	t.Logf("burst of %d: %d arrived", burst, got)
	if got < burst {
		t.Fatalf("lost %d of %d packets in a burst", burst-got, burst)
	}
}

// slowConn forwards like the tunnel does, a little slower than the stream server sends
type slowConn struct{ *net.UDPConn }

func (s *slowConn) WriteTo(b []byte, a net.Addr) (int, error) {
	time.Sleep(20 * time.Microsecond)
	return s.UDPConn.WriteTo(b, a)
}

// relayConn stands in for Tailscale sending through a relay: a queue of 32 packets that drops the oldest when full
// (and counts it), emptied at a steady rate (the connection to the relay).
type relayConn struct {
	*net.UDPConn
	q       chan []byte
	dropped atomic.Int64
}

func newRelayConn(c *net.UDPConn, to *net.UDPAddr, perSec int) *relayConn {
	r := &relayConn{UDPConn: c, q: make(chan []byte, 32)}
	go func() {
		gap := time.Second / time.Duration(perSec)
		next := time.Now()
		for b := range r.q {
			if _, err := c.WriteToUDP(b, to); err != nil {
				return
			}
			next = next.Add(gap)
			if d := time.Until(next); d > 0 {
				time.Sleep(d)
			} else if d < -10*time.Millisecond {
				next = time.Now()
			}
		}
	}()
	return r
}

func (r *relayConn) WriteTo(b []byte, _ net.Addr) (int, error) {
	p := append([]byte(nil), b...)
	for {
		select {
		case r.q <- p:
			return len(b), nil
		default:
			select { // full: drop the oldest, like Tailscale
			case <-r.q:
				r.dropped.Add(1)
			default:
			}
		}
	}
}

// Keyframe bursts to a device reached through a slow relay: unpaced, most of each is lost; paced, the pace adapts
// to the relay after the first and the rest arrive (nearly) whole.
func TestUDPBurstThroughTailscaleRelay(t *testing.T) {
	for _, relaySpeed := range []int{600, 1500, 5000} {
		for _, paced := range []bool{false, true} {
			got := relayBursts(t, relaySpeed, paced)
			t.Logf("relay %d packets/s, paced=%v: %v of %d arrived in each burst", relaySpeed, paced, got, relayTestBurst)
			if paced { // the stream's error correction rebuilds a few lost packets per frame: allow 3%
				for i, g := range got[1:] {
					if g < relayTestBurst*97/100 {
						t.Errorf("relay %d packets/s: burst %d lost %d packets", relaySpeed, i+2, relayTestBurst-g)
					}
				}
			}
		}
	}
}

const relayTestBurst = 300

func relayBursts(t *testing.T, relaySpeed int, paced bool) []int {
	const size = 1200
	srv, _ := net.ListenUDP("udp", &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1)})
	defer srv.Close()
	go func() {
		b := make([]byte, 2048)
		pkt := make([]byte, size)
		for {
			_, from, err := srv.ReadFromUDP(b)
			if err != nil {
				return
			}
			for i := 0; i < relayTestBurst; i++ {
				srv.WriteToUDP(pkt, from)
			}
		}
	}()
	outside, _ := net.ListenUDP("udp", &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1)})
	defer outside.Close()
	bigBuffers(outside)
	pcSide, _ := net.ListenUDP("udp", &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1)})
	defer pcSide.Close()
	conn := newRelayConn(pcSide, outside.LocalAddr().(*net.UDPAddr), relaySpeed)
	go relayUDPToLocal(conn, nil, srv.LocalAddr().(*net.UDPAddr), func(net.Addr) bool { return paced },
		conn.dropped.Load, func(s string) { t.Log(s) })

	var got []int
	b := make([]byte, 2048)
	for i := 0; i < 5; i++ {
		outside.WriteToUDP([]byte("go"), pcSide.LocalAddr().(*net.UDPAddr))
		n := 0
		for {
			outside.SetReadDeadline(time.Now().Add(700 * time.Millisecond))
			if _, _, err := outside.ReadFromUDP(b); err != nil {
				break
			}
			n++
		}
		got = append(got, n)
	}
	return got
}
