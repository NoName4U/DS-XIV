package tunnel

import (
	"net"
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
	go relayUDPToLocal(&slowConn{pcSide}, nil, srv.LocalAddr().(*net.UDPAddr), func(s string) { t.Log(s) })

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
