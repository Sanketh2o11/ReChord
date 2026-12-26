// Command loadtest fills a Listen Together server with pretend listeners that
// behave like the app, then reports whether anybody would have noticed.
//
// It needs JAM_TRUST_PROXY=true on the server: every party gets its own
// X-Forwarded-For address, since one address may only start two a minute.
// Only point it at a server you run.
package main

import (
	"bytes"
	"encoding/json"
	"flag"
	"fmt"
	"io"
	"math/rand"
	"net/http"
	"os"
	"sort"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	"github.com/gorilla/websocket"
)

const (
	pingEvery    = 15 * time.Second // the app's PING_INTERVAL_MS
	reportEvery  = 10 * time.Second // the app's REPORT_INTERVAL_MS
	healthEvery  = 10 * time.Second // the app's HEALTH_POLL_INTERVAL_MS
	controlEvery = 20 * time.Second // a busy party: somebody seeks three times a minute
)

type samples struct {
	mu sync.Mutex
	ms []float64
}

func (s *samples) add(d float64) { s.mu.Lock(); s.ms = append(s.ms, d); s.mu.Unlock() }

func (s *samples) at(q float64) float64 {
	s.mu.Lock()
	defer s.mu.Unlock()
	if len(s.ms) == 0 {
		return -1
	}
	sort.Float64s(s.ms)
	return s.ms[int(q*float64(len(s.ms)-1))]
}

func (s *samples) count() int { s.mu.Lock(); defer s.mu.Unlock(); return len(s.ms) }

type party struct {
	code   string
	ip     string
	seekAt atomic.Int64 // UnixNano of the seek still travelling
}

type listener struct {
	party *party
	token string
	host  bool

	mu        sync.Mutex
	conn      *websocket.Conn
	lastState time.Time
	leaving   atomic.Bool
}

var (
	base, wsBase string
	client       = &http.Client{Timeout: 30 * time.Second, Transport: &http.Transport{
		MaxIdleConnsPerHost: 500, MaxConnsPerHost: 500,
	}}
	dialer = websocket.Dialer{HandshakeTimeout: 30 * time.Second}

	measuring               atomic.Bool
	rtt, control, gaps, web samples
	drops, refusals, webBad atomic.Int64
	start                   = time.Now()
)

func sinceStartMs() float64 { return float64(time.Since(start).Microseconds()) / 1000 }

func post(path, ip string, body map[string]any) (int, map[string]any, error) {
	b, _ := json.Marshal(body)
	req, err := http.NewRequest(http.MethodPost, base+path, bytes.NewReader(b))
	if err != nil {
		return 0, nil, err
	}
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("X-Forwarded-For", ip)
	res, err := client.Do(req)
	if err != nil {
		return 0, nil, err
	}
	defer res.Body.Close()
	var out map[string]any
	err = json.NewDecoder(res.Body).Decode(&out)
	return res.StatusCode, out, err
}

func identity(p, m, size int) map[string]any {
	return map[string]any{
		"userId": fmt.Sprintf("load-u-%d-%d", p, m), "deviceId": fmt.Sprintf("load-d-%d-%d", p, m),
		"displayName": fmt.Sprintf("Listener %d", m), "maxMembers": size,
		"avatarUrl": "https://example.com/" + strings.Repeat("a", 100),
	}
}

// fill creates one party and joins the rest of its members.
func fill(index, size int) ([]*listener, error) {
	p := &party{ip: fmt.Sprintf("10.%d.%d.1", index/250, index%250)}
	var out []*listener
	for m := 0; m < size; m++ {
		path, want := "/api/parties", http.StatusCreated
		if m > 0 {
			path, want = "/api/parties/"+p.code+"/join", http.StatusOK
		}
		status, body, err := post(path, p.ip, identity(index, m, size))
		if err != nil || status != want {
			return nil, fmt.Errorf("party %d member %d: status %d, %v, %v", index, m, status, body["error"], err)
		}
		p.code, _ = body["code"].(string)
		token, _ := body["token"].(string)
		out = append(out, &listener{party: p, token: token, host: m == 0})
	}
	return out, nil
}

// connect opens the socket, waits for the welcome, and keeps reading.
func (l *listener) connect() error {
	header := http.Header{"Authorization": {"Bearer " + l.token}, "X-Forwarded-For": {l.party.ip}}
	conn, _, err := dialer.Dial(wsBase+"/ws/parties/"+l.party.code, header)
	if err != nil {
		return err
	}
	_ = conn.SetReadDeadline(time.Now().Add(30 * time.Second))
	for {
		var frame map[string]any
		if err := conn.ReadJSON(&frame); err != nil {
			conn.Close()
			return err
		}
		if frame["type"] == "welcome" {
			break
		}
	}
	_ = conn.SetReadDeadline(time.Time{})
	l.mu.Lock()
	l.conn, l.lastState = conn, time.Now()
	l.mu.Unlock()
	l.leaving.Store(false)
	go l.read(conn)
	return nil
}

func (l *listener) read(conn *websocket.Conn) {
	for {
		var frame map[string]any
		if err := conn.ReadJSON(&frame); err != nil {
			if !l.leaving.Load() {
				drops.Add(1)
			}
			return
		}
		switch frame["type"] {
		case "pong":
			if sent, ok := frame["clientMs"].(float64); ok && measuring.Load() {
				rtt.add(sinceStartMs() - sent)
			}
		case "state":
			now := time.Now()
			l.mu.Lock()
			gap := now.Sub(l.lastState)
			l.lastState = now
			l.mu.Unlock()
			if measuring.Load() {
				gaps.add(float64(gap.Milliseconds()))
			}
		case "activity":
			if sent := l.party.seekAt.Load(); frame["action"] == "seek" && sent > 0 && measuring.Load() {
				control.add(float64(time.Now().UnixNano()-sent) / 1e6)
			}
		case "error":
			refusals.Add(1)
		}
	}
}

func (l *listener) send(v any) {
	l.mu.Lock()
	defer l.mu.Unlock()
	if l.conn != nil {
		_ = l.conn.SetWriteDeadline(time.Now().Add(10 * time.Second))
		_ = l.conn.WriteJSON(v)
	}
}

// every runs do at a steady pace from a random start, as unrelated phones would.
func every(d time.Duration, stop <-chan struct{}, do func()) {
	timer := time.NewTimer(time.Duration(rand.Int63n(int64(d))))
	defer timer.Stop()
	for {
		select {
		case <-stop:
			return
		case <-timer.C:
			do()
			timer.Reset(d)
		}
	}
}

func (l *listener) behave(stop <-chan struct{}) {
	go every(pingEvery, stop, func() { l.send(map[string]any{"type": "ping", "clientMs": sinceStartMs()}) })
	go every(reportEvery, stop, func() {
		l.send(map[string]any{"type": "report", "positionMs": 1000, "isPlaying": false})
	})
	go every(healthEvery, stop, health)
	if l.host {
		go every(controlEvery, stop, func() {
			l.party.seekAt.Store(time.Now().UnixNano())
			l.send(map[string]any{"type": "control", "action": "seek", "positionMs": rand.Intn(200000)})
		})
	}
}

func health() {
	began := time.Now()
	res, err := client.Get(base + "/healthz")
	if err != nil {
		webBad.Add(1)
		return
	}
	_, _ = io.Copy(io.Discard, res.Body)
	res.Body.Close()
	if res.StatusCode != http.StatusOK {
		webBad.Add(1)
	} else if measuring.Load() {
		web.add(float64(time.Since(began).Microseconds()) / 1000)
	}
}

func startQueue() map[string]any {
	queue := make([]map[string]any, 26)
	for i := range queue {
		queue[i] = map[string]any{
			"videoId": fmt.Sprintf("load-video-%02d", i), "title": fmt.Sprintf("A song with a fairly normal title %02d", i),
			"artist": "Some Artist, Another Artist", "durationMs": 215000,
			"thumbnailUrl": "https://example.com/" + strings.Repeat("t", 100),
		}
	}
	return map[string]any{"type": "control", "action": "setQueue", "queue": queue, "queueIndex": 0}
}

// inParallel runs do for each index, at most limit at a time, and counts failures.
func inParallel(n, limit int, do func(i int) error) (failed int64) {
	var wg sync.WaitGroup
	var bad atomic.Int64
	slots := make(chan struct{}, limit)
	for i := 0; i < n; i++ {
		wg.Add(1)
		slots <- struct{}{}
		go func(i int) {
			defer func() { <-slots; wg.Done() }()
			if err := do(i); err != nil && bad.Add(1) <= 5 {
				fmt.Fprintln(os.Stderr, err)
			}
		}(i)
	}
	wg.Wait()
	return bad.Load()
}

func main() {
	url := flag.String("url", "http://127.0.0.1:8000", "server under test")
	parties := flag.Int("parties", 200, "parties to fill")
	members := flag.Int("members", 5, "listeners in each party")
	hold := flag.Duration("hold", time.Minute, "how long to measure")
	flag.Parse()
	base = strings.TrimRight(*url, "/")
	wsBase = "ws" + strings.TrimPrefix(base, "http")
	total := *parties * *members

	failures := []string{}
	check := func(ok bool, format string, args ...any) {
		line := fmt.Sprintf(format, args...)
		if ok {
			fmt.Println("PASS ", line)
			return
		}
		fmt.Println("FAIL ", line)
		failures = append(failures, line)
	}

	groups := make([][]*listener, *parties)
	began := time.Now()
	failed := inParallel(*parties, 20, func(i int) (err error) { groups[i], err = fill(i, *members); return })
	check(failed == 0, "%d parties filled in %.1fs (%d failed)", *parties, time.Since(began).Seconds(), failed)
	if failed > 0 {
		os.Exit(1)
	}
	var all []*listener
	for _, g := range groups {
		all = append(all, g...)
	}
	status, body, err := post("/api/parties", "10.250.0.1", identity(*parties, 0, *members))
	check(err == nil && status == http.StatusServiceUnavailable && body["error"] == "server_full",
		"one party too many is refused politely (status %d, %v)", status, body["error"])

	began = time.Now()
	failed = inParallel(total, 50, func(i int) error { return all[i].connect() })
	check(failed == 0, "%d listeners connected in %.1fs (%d failed)", total, time.Since(began).Seconds(), failed)

	stop := make(chan struct{})
	for _, l := range all {
		if l.host {
			l.send(startQueue())
		}
		l.behave(stop)
	}
	time.Sleep(10 * time.Second) // let the queues and the first beats settle
	measuring.Store(true)
	time.Sleep(*hold)
	measuring.Store(false)

	check(drops.Load() == 0, "nobody was cut off (%d drops)", drops.Load())
	check(refusals.Load() == 0, "no message was refused (%d refused)", refusals.Load())
	wantPings := int(float64(total) * hold.Seconds() / pingEvery.Seconds() * 0.8)
	check(rtt.count() >= wantPings && rtt.at(.95) < 250, "server answers a ping: middle %.1f ms, 95%% under %.1f ms, worst %.1f ms (%d answers)",
		rtt.at(.5), rtt.at(.95), rtt.at(1), rtt.count())
	check(control.count() > 0 && control.at(.95) < 500, "a skip reaches everyone: middle %.1f ms, 95%% under %.1f ms, worst %.1f ms (%d arrivals)",
		control.at(.5), control.at(.95), control.at(1), control.count())
	check(gaps.count() > 0 && gaps.at(1) < 7500, "longest silence between position updates %.0f ms (sent every 5000)", gaps.at(1))
	check(webBad.Load() == 0 && web.at(.95) < 500, "health checks: 95%% under %.1f ms (%d failed)", web.at(.95), webBad.Load())

	// Everybody loses the connection at once, as when Cloudflare or the network
	// restarts, and every phone comes straight back.
	for _, l := range all {
		l.leaving.Store(true)
		l.mu.Lock()
		if l.conn != nil {
			l.conn.Close()
		}
		l.mu.Unlock()
	}
	time.Sleep(time.Second) // the old readers must be gone before leaving is cleared
	began = time.Now()
	failed = inParallel(total, total, func(i int) error { return all[i].connect() })
	took := time.Since(began).Seconds()
	check(failed == 0 && took < 30, "all %d came back after a full cut in %.1fs (%d failed)", total, took, failed)
	time.Sleep(10 * time.Second)
	check(drops.Load() == 0, "and they stayed (%d drops)", drops.Load())
	close(stop)

	if len(failures) > 0 {
		fmt.Printf("%d check(s) failed\n", len(failures))
		os.Exit(1)
	}
}
