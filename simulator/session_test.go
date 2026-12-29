package main

import (
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	"github.com/gorilla/websocket"
)

// Plugging in again long after the last picture must still reach the window.
func TestNewsArrivesLongAfterThePicture(t *testing.T) {
	old := windowPatience
	windowPatience = 100 * time.Millisecond
	defer func() { windowPatience = old }()

	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		conn, err := (&websocket.Upgrader{}).Upgrade(w, r, nil)
		if err != nil {
			return
		}
		defer conn.Close()
		page := &window{conn: conn}
		page.show([]byte("picture"))
		time.Sleep(3 * windowPatience)
		page.tell(news{State: "connected"})
	}))
	defer server.Close()

	conn, _, err := websocket.DefaultDialer.Dial(strings.Replace(server.URL, "http", "ws", 1), nil)
	if err != nil {
		t.Fatal(err)
	}
	defer conn.Close()
	conn.SetReadDeadline(time.Now().Add(5 * time.Second))
	if _, _, err := conn.ReadMessage(); err != nil {
		t.Fatal(err)
	}
	var n news
	if err := conn.ReadJSON(&n); err != nil || n.State != "connected" {
		t.Fatalf("got %+v, %v", n, err)
	}
}
