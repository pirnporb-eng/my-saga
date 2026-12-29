// My Saga Car Simulator plays the part of the car, so My Saga can be tried without one.
// The phone sends the same picture as to a real CarbitLink car screen, and gets the same touches back.
package main

import (
	"crypto/rand"
	_ "embed"
	"encoding/hex"
	"flag"
	"fmt"
	"log"
	"net"
	"net/http"
	"os"
	"sync/atomic"
	"time"

	"github.com/gorilla/websocket"
)

//go:embed page.html
var page []byte

func main() {
	address := flag.String("address", "127.0.0.1:0", "where the window gets its page from")
	noWindow := flag.Bool("no-window", false, "only print the page's address")
	flag.Parse()

	listener, err := net.Listen("tcp", *address)
	if err != nil {
		log.Fatal(err)
	}
	host := listener.Addr().String()
	secret := newSecret()
	url := fmt.Sprintf("http://%s/%s/", host, secret)

	var windows atomic.Int32
	lastSeen := time.Now()
	mux := http.NewServeMux()
	mux.HandleFunc("GET /"+secret+"/{$}", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "text/html; charset=utf-8")
		w.Header().Set("Cache-Control", "no-store")
		w.Write(page)
	})
	upgrader := websocket.Upgrader{ReadBufferSize: 4096, WriteBufferSize: 256 * 1024}
	mux.HandleFunc("GET /"+secret+"/car", func(w http.ResponseWriter, r *http.Request) {
		conn, err := upgrader.Upgrade(w, r, nil) // also refuses other websites
		if err != nil {
			return
		}
		windows.Add(1)
		serveWindow(conn)
		lastSeen = time.Now()
		windows.Add(-1)
	})

	if *noWindow {
		fmt.Println(url)
	} else {
		openWindow(url)
		go func() { // the program ends together with its window
			for range time.Tick(2 * time.Second) {
				if windows.Load() == 0 && time.Since(lastSeen) > 60*time.Second {
					os.Exit(0)
				}
			}
		}()
	}
	log.Fatal(http.Serve(listener, mux))
}

func newSecret() string {
	b := make([]byte, 16)
	rand.Read(b)
	return hex.EncodeToString(b)
}
