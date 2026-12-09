package tunnel

import (
	"bytes"
	"fmt"
	"io"
	"net"
	"testing"
	"time"
)

// echoUDP answers every packet with "re:" + the packet, like a stream server answering a client.
func echoUDP(t *testing.T) *net.UDPConn {
	t.Helper()
	c, err := net.ListenUDP("udp", &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1)})
	if err != nil {
		t.Fatal(err)
	}
	go func() {
		b := make([]byte, 2048)
		for {
			n, from, err := c.ReadFromUDP(b)
			if err != nil {
				return
			}
			c.WriteToUDP(append([]byte("re:"), b[:n]...), from)
		}
	}()
	return c
}

// The handheld's 127.0.0.1 port -> "tailnet" -> the PC's port -> the stream server, and its answers back, for
// two clients at once (the stream's video and audio come from separate sockets).
func TestUDPBothHops(t *testing.T) {
	server := echoUDP(t)
	defer server.Close()

	// PC side: the "tailnet" socket relays to the server
	pcSide, err := net.ListenPacket("udp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	defer pcSide.Close()
	go relayUDPToLocal(pcSide, nil, server.LocalAddr().(*net.UDPAddr), nil, nil, func(s string) { t.Log(s) })

	// handheld side: 127.0.0.1 port relays to the PC side
	local, err := net.ListenUDP("udp", &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1)})
	if err != nil {
		t.Fatal(err)
	}
	defer local.Close()
	go relayUDPToTailnet(local, func() (net.Conn, error) { return net.Dial("udp", pcSide.LocalAddr().String()) }, func(s string) { t.Log(s) })

	for i := 0; i < 2; i++ {
		client, err := net.DialUDP("udp", nil, local.LocalAddr().(*net.UDPAddr))
		if err != nil {
			t.Fatal(err)
		}
		defer client.Close()
		for j := 0; j < 3; j++ {
			msg := []byte(fmt.Sprintf("client%d-%d", i, j))
			client.Write(msg)
			client.SetReadDeadline(time.Now().Add(2 * time.Second))
			b := make([]byte, 2048)
			n, err := client.Read(b)
			if err != nil {
				t.Fatalf("client %d packet %d: %v", i, j, err)
			}
			if want := append([]byte("re:"), msg...); !bytes.Equal(b[:n], want) {
				t.Fatalf("got %q, want %q", b[:n], want)
			}
		}
	}
}

// A large packet (a video frame slice) arrives whole.
func TestUDPLargePacket(t *testing.T) {
	server := echoUDP(t)
	defer server.Close()
	pcSide, _ := net.ListenPacket("udp", "127.0.0.1:0")
	defer pcSide.Close()
	go relayUDPToLocal(pcSide, nil, server.LocalAddr().(*net.UDPAddr), nil, nil, func(s string) { t.Log(s) })
	client, _ := net.Dial("udp", pcSide.LocalAddr().String())
	defer client.Close()
	msg := bytes.Repeat([]byte{7}, 1400)
	client.Write(msg)
	client.SetReadDeadline(time.Now().Add(2 * time.Second))
	b := make([]byte, 4096)
	n, err := client.Read(b)
	if err != nil || n != len(msg)+3 {
		t.Fatalf("n=%d err=%v", n, err)
	}
}

// TCP both ways, including the server closing first (an HTTP answer).
func TestTCP(t *testing.T) {
	srv, _ := net.Listen("tcp", "127.0.0.1:0")
	defer srv.Close()
	go func() {
		for {
			c, err := srv.Accept()
			if err != nil {
				return
			}
			go func(c net.Conn) {
				b := make([]byte, 5)
				io.ReadFull(c, b)
				c.Write(append([]byte("ok:"), b...))
				c.Close()
			}(c)
		}
	}()
	front, _ := net.Listen("tcp", "127.0.0.1:0")
	defer front.Close()
	go serveTCP(front, func() (net.Conn, error) { return net.Dial("tcp", srv.Addr().String()) }, func(s string) { t.Log(s) })

	c, err := net.Dial("tcp", front.Addr().String())
	if err != nil {
		t.Fatal(err)
	}
	c.Write([]byte("hello"))
	c.SetReadDeadline(time.Now().Add(2 * time.Second))
	got, err := io.ReadAll(c)
	if err != nil || string(got) != "ok:hello" {
		t.Fatalf("got %q err %v", got, err)
	}
}
