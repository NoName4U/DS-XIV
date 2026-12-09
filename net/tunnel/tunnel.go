// Package tunnel is DS-XIV's "away from home" connection: an embedded Tailscale node (tsnet) in DS-XIV Desktop and
// in the DS-XIV app, so the handheld reaches the PC from any network without opening router ports and without a
// separate VPN app. The player signs in once with a free Tailscale account on each side.
//
//   - The PC side (Expose) makes the PC's own ports (the stream server, DS-XIV Desktop's link, the XIV Duo plugin)
//     reachable on the player's tailnet.
//   - The handheld side (Forward) opens the same ports on 127.0.0.1 on the handheld, each carried to the PC.
//     The stream (Moonlight), the DS-XIV link and the companion then just use 127.0.0.1.
//
// Part of DS-XIV, GPL-3.0. Uses Tailscale (BSD-3-Clause).
package tunnel

import (
	"context"
	"errors"
	"fmt"
	"io"
	"net"
	"net/netip"
	"sort"
	"strings"
	"sync"
	"time"

	"tailscale.com/ipn"
	"tailscale.com/tsnet"
	"tailscale.com/util/clientmetric"
)

// Status is what the apps show: whether the node is signed in and connected, and the other devices it sees.
type Status struct {
	// State: "Starting", "NeedsLogin", "NeedsMachineAuth", "Running", "Stopped", or "Error"
	State string `json:"state"`
	// AuthURL is the sign-in page while State is NeedsLogin (empty until Tailscale hands one out)
	AuthURL string `json:"authURL,omitempty"`
	// IP is this device's tailnet IPv4 address once Running
	IP string `json:"ip,omitempty"`
	// Name is this device's name on the tailnet
	Name string `json:"name,omitempty"`
	// Account is the signed-in account (e-mail or login name)
	Account string `json:"account,omitempty"`
	Peers   []Peer `json:"peers,omitempty"`
	Error   string `json:"error,omitempty"`
}

// Peer is another device on the same tailnet.
type Peer struct {
	Name   string `json:"name"`
	IP     string `json:"ip"`
	Online bool   `json:"online"`
	OS     string `json:"os,omitempty"`
	// Direct is true when traffic goes straight between the devices, false when it goes through a Tailscale relay
	Direct bool `json:"direct"`
}

// Node is one embedded Tailscale device.
type Node struct {
	srv  *tsnet.Server
	logf func(string)

	// localIP is where Forward opens its ports (127.0.0.1; tests use another loopback address)
	localIP net.IP
	// ExposeFrom is the local address Expose's connections come from, so the PC's services can tell a tailnet
	// device from a program on the PC itself (DS-XIV Desktop uses 127.0.0.2). Nil: any.
	ExposeFrom net.IP

	// relayed holds the tailnet addresses (string) of devices reached through a Tailscale relay, as last seen by Status
	relayed sync.Map

	mu       sync.Mutex
	started  bool
	closers  []io.Closer
	startErr error
}

// New makes a node that keeps its keys and login in dir, and shows up on the tailnet as hostname.
func New(dir, hostname string, logf func(string)) *Node {
	if logf == nil {
		logf = func(string) {}
	}
	n := &Node{logf: logf, localIP: net.IPv4(127, 0, 0, 1)}
	n.srv = &tsnet.Server{
		Dir:      dir,
		Hostname: hostname,
		// Tailscale's own detailed logs only go to our log, at a low volume
		Logf:     func(format string, a ...any) {},
		UserLogf: func(format string, a ...any) { logf(fmt.Sprintf(format, a...)) },
	}
	return n
}

// Start connects to Tailscale in the background (it doesn't wait for a sign-in).
func (n *Node) Start() error {
	n.mu.Lock()
	defer n.mu.Unlock()
	if n.started {
		return n.startErr
	}
	n.started = true
	n.startErr = n.srv.Start()
	return n.startErr
}

// Close disconnects (the login is kept in dir).
func (n *Node) Close() error {
	n.mu.Lock()
	cs := n.closers
	n.closers = nil
	n.mu.Unlock()
	for _, c := range cs {
		c.Close()
	}
	return n.srv.Close()
}

// Status reports the node's state. When it needs a sign-in it asks Tailscale for a sign-in page if there isn't one yet.
func (n *Node) Status(ctx context.Context) Status {
	lc, err := n.srv.LocalClient()
	if err != nil {
		return Status{State: "Error", Error: err.Error()}
	}
	st, err := lc.Status(ctx)
	if err != nil {
		return Status{State: "Starting", Error: err.Error()}
	}
	out := Status{State: st.BackendState, AuthURL: st.AuthURL}
	if out.State == ipn.NeedsLogin.String() && out.AuthURL == "" {
		// ask for a sign-in page; it shows up in a later Status
		go func() {
			c, cancel := context.WithTimeout(context.Background(), 20*time.Second)
			defer cancel()
			if err := lc.StartLoginInteractive(c); err != nil {
				n.logf("tunnel: start sign-in: " + err.Error())
			}
		}()
	}
	if st.Self != nil {
		out.Name = st.Self.HostName
		for _, a := range st.Self.TailscaleIPs {
			if a.Is4() {
				out.IP = a.String()
			}
		}
		if u, ok := st.User[st.Self.UserID]; ok {
			out.Account = u.LoginName
		}
	}
	for _, p := range st.Peer {
		peer := Peer{Name: p.HostName, Online: p.Online, OS: p.OS, Direct: p.CurAddr != ""}
		for _, a := range p.TailscaleIPs {
			if a.Is4() {
				peer.IP = a.String()
			}
		}
		out.Peers = append(out.Peers, peer)
		if peer.IP != "" {
			if peer.Direct {
				n.relayed.Delete(peer.IP)
			} else {
				n.relayed.Store(peer.IP, true)
			}
		}
	}
	sort.Slice(out.Peers, func(i, j int) bool { return out.Peers[i].Name < out.Peers[j].Name })
	return out
}

// Logout signs this device out of Tailscale (it will need a new sign-in).
func (n *Node) Logout(ctx context.Context) error {
	lc, err := n.srv.LocalClient()
	if err != nil {
		return err
	}
	return lc.Logout(ctx)
}

// WaitRunning waits until the node is signed in and connected.
func (n *Node) WaitRunning(ctx context.Context) (netip.Addr, error) {
	for {
		ip4, _ := n.srv.TailscaleIPs()
		if ip4.IsValid() {
			st := n.Status(ctx)
			if st.State == ipn.Running.String() {
				return ip4, nil
			}
		}
		select {
		case <-ctx.Done():
			return netip.Addr{}, ctx.Err()
		case <-time.After(500 * time.Millisecond):
		}
	}
}

// NetworkChanged tells Tailscale the device's network changed (Wi-Fi to mobile data, say), so it finds a new path at
// once. Android apps call it from their network callback: the app sandbox hides the system's own change events.
func (n *Node) NetworkChanged() {
	if sys := n.srv.Sys(); sys != nil {
		if nm, ok := sys.NetMon.GetOK(); ok && nm != nil {
			nm.InjectEvent()
		}
	}
}

func (n *Node) keep(c io.Closer) {
	n.mu.Lock()
	n.closers = append(n.closers, c)
	n.mu.Unlock()
}

// ---- the PC side ----

// Expose makes 127.0.0.1's tcp and udp ports reachable on this node's tailnet address (same port numbers).
// It waits until the node is running.
func (n *Node) Expose(ctx context.Context, tcp, udp []int) error {
	ip, err := n.WaitRunning(ctx)
	if err != nil {
		return err
	}
	for _, p := range tcp {
		ln, err := n.srv.Listen("tcp", fmt.Sprintf(":%d", p))
		if err != nil {
			return fmt.Errorf("tailnet tcp %d: %w", p, err)
		}
		n.keep(ln)
		target := fmt.Sprintf("127.0.0.1:%d", p)
		d := net.Dialer{Timeout: 5 * time.Second}
		if n.ExposeFrom != nil {
			d.LocalAddr = &net.TCPAddr{IP: n.ExposeFrom}
		}
		go serveTCP(ln, func() (net.Conn, error) { return d.Dial("tcp", target) }, n.logf)
	}
	for _, p := range udp {
		pc, err := n.srv.ListenPacket("udp", netip.AddrPortFrom(ip, uint16(p)).String())
		if err != nil {
			return fmt.Errorf("tailnet udp %d: %w", p, err)
		}
		n.keep(pc)
		target := &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1), Port: p}
		var from *net.UDPAddr
		if n.ExposeFrom != nil {
			from = &net.UDPAddr{IP: n.ExposeFrom}
		}
		go relayUDPToLocal(pc, from, target, n.isRelayed, nil, n.logf)
	}
	return nil
}

// isRelayed: traffic to this tailnet address goes through a Tailscale relay (as of the last Status).
func (n *Node) isRelayed(a net.Addr) bool {
	var ip string
	switch v := a.(type) {
	case *net.UDPAddr:
		ip = v.IP.String()
	default:
		h, _, err := net.SplitHostPort(a.String())
		if err != nil {
			return false
		}
		ip = h
	}
	_, ok := n.relayed.Load(ip)
	return ok
}

// ---- the handheld side ----

// Forward opens tcp and udp ports on 127.0.0.1 that carry everything to the same ports at peerIP on the tailnet.
// Ports already forwarded by an earlier call are closed first.
func (n *Node) Forward(peerIP string, tcp, udp []int) error {
	n.mu.Lock()
	old := n.closers
	n.closers = nil
	n.mu.Unlock()
	for _, c := range old {
		c.Close()
	}
	if _, err := netip.ParseAddr(peerIP); err != nil {
		return fmt.Errorf("peer address %q: %w", peerIP, err)
	}
	var errs []string
	for _, p := range tcp {
		ln, err := net.Listen("tcp", net.JoinHostPort(n.localIP.String(), fmt.Sprint(p)))
		if err != nil {
			errs = append(errs, fmt.Sprintf("tcp %d: %v", p, err))
			continue
		}
		n.keep(ln)
		dst := fmt.Sprintf("%s:%d", peerIP, p)
		go serveTCP(ln, func() (net.Conn, error) {
			ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
			defer cancel()
			return n.srv.Dial(ctx, "tcp", dst)
		}, n.logf)
	}
	for _, p := range udp {
		pc, err := net.ListenUDP("udp", &net.UDPAddr{IP: n.localIP, Port: p})
		if err != nil {
			errs = append(errs, fmt.Sprintf("udp %d: %v", p, err))
			continue
		}
		bigBuffers(pc)
		n.keep(pc)
		dst := fmt.Sprintf("%s:%d", peerIP, p)
		go relayUDPToTailnet(pc, func() (net.Conn, error) {
			ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
			defer cancel()
			return n.srv.Dial(ctx, "udp", dst)
		}, n.logf)
	}
	if len(errs) > 0 {
		return errors.New("couldn't open " + strings.Join(errs, ", "))
	}
	return nil
}

// ---- forwarding ----

// serveTCP accepts on ln and joins each connection to a new one from dial.
func serveTCP(ln net.Listener, dial func() (net.Conn, error), logf func(string)) {
	for {
		c, err := ln.Accept()
		if err != nil {
			return
		}
		go func() {
			defer c.Close()
			up, err := dial()
			if err != nil {
				logf("tunnel: tcp " + ln.Addr().String() + ": " + err.Error())
				return
			}
			defer up.Close()
			join(c, up)
		}()
	}
}

// join copies both ways until either side closes.
func join(a, b net.Conn) {
	done := make(chan struct{}, 2)
	go func() { io.Copy(a, b); closeWrite(a); done <- struct{}{} }()
	go func() { io.Copy(b, a); closeWrite(b); done <- struct{}{} }()
	<-done
	<-done
}

func closeWrite(c net.Conn) {
	if cw, ok := c.(interface{ CloseWrite() error }); ok {
		cw.CloseWrite()
	} else {
		c.Close()
	}
}

// pump reads packets as fast as they come into a queue, and a second goroutine forwards them. A keyframe arrives as a
// burst of hundreds of packets; reading only as fast as the tunnel forwards overflowed the socket and dropped most of
// the burst (smeared, broken video until the next full frame: seen on mobile data in 0.6.0). Returns when read fails.
func pump(read func([]byte) (int, error), write func([]byte)) {
	q := make(chan []byte, udpQueue)
	done := make(chan struct{})
	go func() {
		for b := range q {
			write(b)
			packetPool.Put(b[:cap(b)])
		}
		close(done)
	}()
	for {
		b := packetPool.Get().([]byte)
		m, err := read(b)
		if err != nil {
			packetPool.Put(b)
			break
		}
		select {
		case q <- b[:m]:
		default:
			packetPool.Put(b) // a full queue (seconds of video): drop rather than stall
		}
	}
	close(q)
	<-done
}

// udpQueue packets wait to be forwarded (a few large keyframes; at most 16 MB)
const udpQueue = 4096

// stream packets are under 1.5 KB (the app's packet size plus headers); 4 KB leaves room
var packetPool = sync.Pool{New: func() any { return make([]byte, 4096) }}

// bigBuffers asks the system for socket buffers that hold a keyframe burst (Windows' default is 64 KB).
func bigBuffers(c *net.UDPConn) {
	c.SetReadBuffer(8 << 20)
	c.SetWriteBuffer(8 << 20)
}

// Through a relay, at most relayBurst packets go out back to back (under Tailscale's queue of 32). The average rate
// adapts: it starts at relayStartRate packets a second, drops when Tailscale reports that it dropped packets on
// their way to the relay, and creeps back up while it doesn't.
const (
	relayBurst     = 20
	relayStartRate = 2800 // about 30 Mbit/s of stream packets
	relayMinRate   = 250
	relayMaxRate   = 8000
)

// pacer is a token bucket whose rate adapts to drops (a counter that goes up when packets are lost).
type pacer struct {
	drops     func() int64
	rate      float64
	tokens    float64
	last      time.Time
	checkedAt time.Time
	lastDrops int64
	cutAt     time.Time
}

func newPacer(drops func() int64) *pacer {
	return &pacer{drops: drops, rate: relayStartRate}
}

func (p *pacer) wait() {
	now := time.Now()
	if p.last.IsZero() {
		p.tokens = relayBurst
		p.checkedAt = now
		if p.drops != nil {
			p.lastDrops = p.drops()
		}
	} else {
		p.tokens = min(relayBurst, p.tokens+now.Sub(p.last).Seconds()*p.rate)
	}
	p.last = now
	if p.drops != nil && now.Sub(p.checkedAt) >= 25*time.Millisecond {
		p.checkedAt = now
		d := p.drops()
		if d > p.lastDrops {
			if now.Sub(p.cutAt) > 100*time.Millisecond { // one cut per round of drops
				p.rate = max(relayMinRate, p.rate*0.6)
				p.cutAt = now
			}
		} else if now.Sub(p.cutAt) > 3*time.Second {
			p.rate = min(relayMaxRate, p.rate*1.01) // about +10% a second while sending
		}
		p.lastDrops = d
	}
	if p.tokens < 1 {
		time.Sleep(time.Duration((1 - p.tokens) / p.rate * float64(time.Second)))
		after := time.Now()
		p.tokens = min(relayBurst, p.tokens+after.Sub(now).Seconds()*p.rate)
		p.last = after
	}
	p.tokens--
}

// tailscaleRelayDrops counts the packets Tailscale dropped on their way to a relay (its queue was full).
func tailscaleRelayDrops() int64 {
	var n int64
	for _, m := range clientmetric.Metrics() {
		switch m.Name() {
		case "magicsock_send_derp_dropped", "magicsock_send_derp_error_queue":
			n += m.Value()
		}
	}
	return n
}

// udpIdle closes a UDP flow nobody used for this long.
const udpIdle = 2 * time.Minute

// relayUDPToLocal (PC side): packets arriving on the tailnet go to target from one local socket per sender,
// and that socket's replies go back to the sender, so the stream server sees each sender as its own client.
//
// relayed (may be nil) says whether a sender is reached through a Tailscale relay. Tailscale queues only 32 packets
// on their way to a relay and drops the oldest beyond that, so a keyframe sent as one burst of hundreds of packets
// lost most of itself (scrambled video). Packets to a relayed sender are paced instead (see pacer).
// drops counts packets lost on the way to a relay (nil: Tailscale's own count).
func relayUDPToLocal(pc net.PacketConn, local, target *net.UDPAddr, relayed func(net.Addr) bool, drops func() int64, logf func(string)) {
	if drops == nil {
		drops = tailscaleRelayDrops
	}
	var mu sync.Mutex
	flows := map[string]*net.UDPConn{}
	buf := make([]byte, 65535)
	for {
		nr, from, err := pc.ReadFrom(buf)
		if err != nil {
			mu.Lock()
			for _, f := range flows {
				f.Close()
			}
			mu.Unlock()
			return
		}
		key := from.String()
		mu.Lock()
		f := flows[key]
		if f == nil {
			f, err = net.DialUDP("udp", local, target)
			if err != nil {
				mu.Unlock()
				logf("tunnel: udp to " + target.String() + ": " + err.Error())
				continue
			}
			bigBuffers(f)
			flows[key] = f
			go func(f *net.UDPConn, from net.Addr, key string) {
				pace := newPacer(drops)
				var checked time.Time
				slow := false
				pump(func(b []byte) (int, error) {
					f.SetReadDeadline(time.Now().Add(udpIdle))
					return f.Read(b)
				}, func(b []byte) {
					if relayed != nil {
						if now := time.Now(); now.Sub(checked) > time.Second {
							checked, slow = now, relayed(from)
						}
						if slow {
							pace.wait()
						}
					}
					pc.WriteTo(b, from)
				})
				mu.Lock()
				if flows[key] == f {
					delete(flows, key)
				}
				mu.Unlock()
				f.Close()
			}(f, from, key)
		}
		mu.Unlock()
		f.Write(buf[:nr])
	}
}

// relayUDPToTailnet (handheld side): packets from each local sender go out on their own tailnet flow,
// and that flow's replies come back to the sender.
func relayUDPToTailnet(pc *net.UDPConn, dial func() (net.Conn, error), logf func(string)) {
	var mu sync.Mutex
	flows := map[string]net.Conn{}
	buf := make([]byte, 65535)
	for {
		nr, from, err := pc.ReadFromUDP(buf)
		if err != nil {
			mu.Lock()
			for _, f := range flows {
				f.Close()
			}
			mu.Unlock()
			return
		}
		key := from.String()
		mu.Lock()
		f := flows[key]
		if f == nil {
			f, err = dial()
			if err != nil {
				mu.Unlock()
				logf("tunnel: udp flow: " + err.Error())
				continue
			}
			flows[key] = f
			go func(f net.Conn, from *net.UDPAddr, key string) {
				pump(func(b []byte) (int, error) {
					f.SetReadDeadline(time.Now().Add(udpIdle))
					return f.Read(b)
				}, func(b []byte) { pc.WriteToUDP(b, from) })
				mu.Lock()
				if flows[key] == f {
					delete(flows, key)
				}
				mu.Unlock()
				f.Close()
			}(f, from, key)
		}
		mu.Unlock()
		f.Write(buf[:nr])
	}
}
