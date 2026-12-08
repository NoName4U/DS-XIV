package tunnel

import (
	"context"
	"fmt"
	"io"
	"net"
	"net/http/httptest"
	"testing"
	"time"

	"tailscale.com/ipn/store/mem"
	"tailscale.com/net/netns"
	"tailscale.com/tailcfg"
	"tailscale.com/tstest/integration"
	"tailscale.com/tstest/integration/testcontrol"
	"tailscale.com/types/logger"
)

// Two embedded nodes on a local test tailnet (Tailscale's own test control server and relay):
// "pc" exposes a TCP and a UDP echo service, "phone" forwards them to another loopback address,
// and a client there reaches both, the way the stream and the DS-XIV link would.
func TestEndToEnd(t *testing.T) {
	netns.SetEnabled(false)
	t.Cleanup(func() { netns.SetEnabled(true) })
	derpMap := integration.RunDERPAndSTUN(t, logger.Discard, "127.0.0.1")
	control := &testcontrol.Server{DERPMap: derpMap, DNSConfig: &tailcfg.DNSConfig{Proxied: true}, MagicDNSDomain: "tail-scale.ts.net"}
	control.HTTPTestServer = httptest.NewUnstartedServer(control)
	control.HTTPTestServer.Start()
	t.Cleanup(control.HTTPTestServer.Close)

	mk := func(name string) *Node {
		n := New(t.TempDir(), name, func(s string) { t.Log(name + ": " + s) })
		n.srv.ControlURL = control.HTTPTestServer.URL
		n.srv.Store = new(mem.Store)
		n.srv.Ephemeral = true
		t.Cleanup(func() { n.Close() })
		if err := n.Start(); err != nil {
			t.Fatal(err)
		}
		return n
	}
	ctx, cancel := context.WithTimeout(context.Background(), 60*time.Second)
	defer cancel()

	// the PC's services on 127.0.0.1
	tcpSrv, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	defer tcpSrv.Close()
	go func() {
		for {
			c, err := tcpSrv.Accept()
			if err != nil {
				return
			}
			go func(c net.Conn) {
				if h, _, _ := net.SplitHostPort(c.RemoteAddr().String()); h != "127.0.0.3" {
					t.Errorf("tunnelled connection came from %s, want 127.0.0.3", h)
				}
				b := make([]byte, 4)
				io.ReadFull(c, b)
				c.Write(append([]byte("tcp:"), b...))
				c.Close()
			}(c)
		}
	}()
	tcpPort := tcpSrv.Addr().(*net.TCPAddr).Port
	udpSrv := echoUDP(t)
	defer udpSrv.Close()
	udpPort := udpSrv.LocalAddr().(*net.UDPAddr).Port

	pc := mk("pc")
	pc.ExposeFrom = net.IPv4(127, 0, 0, 3)
	if err := pc.Expose(ctx, []int{tcpPort}, []int{udpPort}); err != nil {
		t.Fatal(err)
	}
	pcIP, _ := pc.srv.TailscaleIPs()
	st := pc.Status(ctx)
	if st.State != "Running" || st.IP != pcIP.String() {
		t.Fatalf("pc status %+v", st)
	}

	phone := mk("phone")
	phone.localIP = net.IPv4(127, 0, 0, 2)
	if _, err := phone.WaitRunning(ctx); err != nil {
		t.Fatal(err)
	}
	if err := phone.Forward(pcIP.String(), []int{tcpPort}, []int{udpPort}); err != nil {
		t.Fatal(err)
	}

	// TCP through the tunnel
	var got []byte
	for i := 0; i < 20; i++ {
		c, err := net.Dial("tcp", fmt.Sprintf("127.0.0.2:%d", tcpPort))
		if err != nil {
			t.Fatal(err)
		}
		c.Write([]byte("ping"))
		c.SetReadDeadline(time.Now().Add(5 * time.Second))
		got, _ = io.ReadAll(c)
		c.Close()
		if string(got) == "tcp:ping" {
			break
		}
		time.Sleep(500 * time.Millisecond)
	}
	if string(got) != "tcp:ping" {
		t.Fatalf("tcp got %q", got)
	}

	// UDP through the tunnel
	u, err := net.Dial("udp", fmt.Sprintf("127.0.0.2:%d", udpPort))
	if err != nil {
		t.Fatal(err)
	}
	defer u.Close()
	ok := false
	b := make([]byte, 2048)
	for i := 0; i < 20 && !ok; i++ {
		u.Write([]byte("frame"))
		u.SetReadDeadline(time.Now().Add(time.Second))
		n, err := u.Read(b)
		ok = err == nil && string(b[:n]) == "re:frame"
	}
	if !ok {
		t.Fatal("udp didn't come back through the tunnel")
	}

	// a full-size stream packet (bigger than the tailnet's 1280-byte MTU)
	big := make([]byte, 1450)
	for i := range big {
		big[i] = byte(i)
	}
	ok = false
	for i := 0; i < 10 && !ok; i++ {
		u.Write(big)
		u.SetReadDeadline(time.Now().Add(time.Second))
		n, err := u.Read(b)
		ok = err == nil && n == len(big)+3
	}
	if !ok {
		t.Fatal("a 1450-byte udp packet didn't make it through")
	}

	// the phone sees the PC as a peer
	ps := phone.Status(ctx)
	found := false
	for _, p := range ps.Peers {
		found = found || p.IP == pcIP.String()
	}
	if !found {
		t.Fatalf("phone doesn't list the pc: %+v", ps)
	}
}
