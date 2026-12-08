// Package dsxivnet is the DS-XIV Android app's "Play anywhere" connection, bound for Java with gomobile
// (com.limelight.dsxiv.dsxivnet.Dsxivnet): an embedded Tailscale device that opens the PC's ports on the handheld's
// 127.0.0.1, so the stream, the DS-XIV link and the companion reach the PC from any network.
//
// Part of DS-XIV, GPL-3.0. Uses Tailscale (BSD-3-Clause).
package dsxivnet

import (
	"context"
	"encoding/json"
	"errors"
	"log"
	"strconv"
	"strings"
	"sync"
	"time"

	"github.com/NoName4U/DS-XIV/net/tunnel"

	// Android: finds the network without the interface list the app sandbox denies, resolves names without
	// /etc/resolv.conf, and trusts Android's own certificate store
	_ "tailscale.com/feature/androidbin"
)

var (
	mu      sync.Mutex
	node    *tunnel.Node
	forward string // the last Forward's arguments, so a repeat is free
)

// Start connects this device to Tailscale (in the background), keeping its keys and sign-in in dir.
// Calling it again while started does nothing.
func Start(dir, hostname string) error {
	mu.Lock()
	defer mu.Unlock()
	if node != nil {
		return nil
	}
	n := tunnel.New(dir, hostname, func(s string) { log.Print("dsxivnet: " + s) })
	if err := n.Start(); err != nil {
		n.Close()
		return err
	}
	node = n
	return nil
}

func current() (*tunnel.Node, error) {
	mu.Lock()
	defer mu.Unlock()
	if node == nil {
		return nil, errors.New("not started")
	}
	return node, nil
}

// Status is the node's tunnel.Status as JSON (state, authURL, ip, name, account, peers, error).
func Status() string {
	n, err := current()
	var st tunnel.Status
	if err != nil {
		st = tunnel.Status{State: "Stopped"}
	} else {
		ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
		st = n.Status(ctx)
		cancel()
	}
	b, _ := json.Marshal(st)
	return string(b)
}

func ports(csv string) ([]int, error) {
	var out []int
	for _, f := range strings.Split(csv, ",") {
		if f = strings.TrimSpace(f); f == "" {
			continue
		}
		p, err := strconv.Atoi(f)
		if err != nil || p <= 0 || p > 65535 {
			return nil, errors.New("bad port " + f)
		}
		out = append(out, p)
	}
	return out, nil
}

// Forward opens the comma-separated tcp and udp ports on 127.0.0.1, each carried to the same port at peerIP
// (the PC's tailnet address). Calling it again with the same arguments does nothing.
func Forward(peerIP, tcp, udp string) error {
	n, err := current()
	if err != nil {
		return err
	}
	key := peerIP + "|" + tcp + "|" + udp
	mu.Lock()
	same := forward == key
	mu.Unlock()
	if same {
		return nil
	}
	t, err := ports(tcp)
	if err != nil {
		return err
	}
	u, err := ports(udp)
	if err != nil {
		return err
	}
	if err := n.Forward(peerIP, t, u); err != nil {
		return err
	}
	mu.Lock()
	forward = key
	mu.Unlock()
	return nil
}

// NetworkChanged: the handheld's network changed (call it from Android's network callback).
func NetworkChanged() {
	if n, err := current(); err == nil {
		n.NetworkChanged()
	}
}

// Logout signs this device out of Tailscale (the next Status asks for a new sign-in).
func Logout() error {
	n, err := current()
	if err != nil {
		return err
	}
	ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
	defer cancel()
	return n.Logout(ctx)
}

// Stop disconnects and closes the forwarded ports (the sign-in is kept).
func Stop() {
	mu.Lock()
	n := node
	node = nil
	forward = ""
	mu.Unlock()
	if n != nil {
		n.Close()
	}
}
