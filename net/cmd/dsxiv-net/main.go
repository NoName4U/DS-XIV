// dsxiv-net is DS-XIV Desktop's "away from home" helper: an embedded Tailscale device for the PC that makes the
// stream server, DS-XIV Desktop's link and the XIV Duo plugin reachable from the player's handheld on any network.
//
// DS-XIV Desktop starts it and talks to it over stdin/stdout:
//   - stdout: one JSON status line (tunnel.Status) whenever something changes, and every 15 s
//   - stdin: "logout" (sign this PC out, then exit), "quit"; it also exits when stdin closes (DS-XIV Desktop quit)
//
// Part of DS-XIV, GPL-3.0. Uses Tailscale (BSD-3-Clause).
package main

import (
	"bufio"
	"context"
	"encoding/json"
	"flag"
	"fmt"
	"log"
	"net"
	"os"
	"strconv"
	"strings"
	"sync"
	"time"

	"github.com/NoName4U/DS-XIV/net/tunnel"
)

func ports(s string) []int {
	var out []int
	for _, f := range strings.Split(s, ",") {
		if f = strings.TrimSpace(f); f == "" {
			continue
		}
		p, err := strconv.Atoi(f)
		if err != nil || p <= 0 || p > 65535 {
			log.Fatalf("bad port %q", f)
		}
		out = append(out, p)
	}
	return out
}

func main() {
	dir := flag.String("dir", "", "where this PC's Tailscale keys and sign-in are kept")
	host := flag.String("hostname", "dsxiv-pc", "this PC's name on the tailnet")
	tcp := flag.String("tcp", "", "TCP ports on 127.0.0.1 to make reachable (comma-separated)")
	udp := flag.String("udp", "", "UDP ports on 127.0.0.1 to make reachable (comma-separated)")
	from := flag.String("from", "127.0.0.2", "local address the forwarded connections come from")
	flag.Parse()
	if *dir == "" {
		log.Fatal("-dir is required")
	}
	if err := os.MkdirAll(*dir, 0o700); err != nil {
		log.Fatal(err)
	}

	var outMu sync.Mutex
	emit := func(v any) {
		b, _ := json.Marshal(v)
		outMu.Lock()
		os.Stdout.Write(append(b, '\n'))
		outMu.Unlock()
	}
	logf := func(s string) { emit(map[string]string{"log": s}) }

	node := tunnel.New(*dir, *host, logf)
	if ip := net.ParseIP(*from); ip != nil {
		node.ExposeFrom = ip
	}
	if err := node.Start(); err != nil {
		emit(tunnel.Status{State: "Error", Error: err.Error()})
		os.Exit(1)
	}
	defer node.Close()

	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()
	exposeErr := make(chan error, 1)
	go func() { exposeErr <- node.Expose(ctx, ports(*tcp), ports(*udp)) }()

	quit := make(chan string, 1)
	go func() {
		sc := bufio.NewScanner(os.Stdin)
		for sc.Scan() {
			switch strings.TrimSpace(sc.Text()) {
			case "logout":
				c, cc := context.WithTimeout(context.Background(), 15*time.Second)
				err := node.Logout(c)
				cc()
				if err != nil {
					logf("sign-out: " + err.Error())
				}
				quit <- "signed out"
				return
			case "quit":
				quit <- "quit"
				return
			}
		}
		quit <- "stdin closed"
	}()

	var last string
	var lastAt time.Time
	var extra string
	tk := time.NewTicker(time.Second)
	defer tk.Stop()
	for {
		select {
		case why := <-quit:
			logf("stopping: " + why)
			return
		case err := <-exposeErr:
			if err != nil && ctx.Err() == nil {
				extra = err.Error()
			}
		case <-tk.C:
		}
		c, cc := context.WithTimeout(ctx, 5*time.Second)
		st := node.Status(c)
		cc()
		if extra != "" && st.Error == "" {
			st.Error = extra
		}
		b, _ := json.Marshal(st)
		if s := string(b); s != last || time.Since(lastAt) > 15*time.Second {
			last, lastAt = s, time.Now()
			emit(st)
		}
	}
}

func init() { log.SetFlags(0); log.SetPrefix(fmt.Sprintf("dsxiv-net: ")) }
