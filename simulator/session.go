package main

import (
	"errors"
	"net"
	"sync"
	"time"

	"github.com/gorilla/websocket"
)

// order is what the window asks for.
type order struct {
	Do            string
	Code, Address string
	Width, Height int
	Kind, X, Y    int
	Kmh           int
	Sharp         bool
	AtX, AtY      float64
	Bigger        float64
	Key           string
}

type news struct {
	State  string `json:"state"`
	Width  int    `json:"width,omitempty"`
	Height int    `json:"height,omitempty"`
	Detail string `json:"detail,omitempty"`
}

// windowPatience is how long the window may take to accept one message.
var windowPatience = 10 * time.Second

// window is the page that shows the car. News and pictures come from different places, so they take turns.
type window struct {
	conn    *websocket.Conn
	writing sync.Mutex
}

func (w *window) tell(n news) {
	w.writing.Lock()
	defer w.writing.Unlock()
	// Without a new time limit the one of the last picture still counts, and after it nothing gets through any more.
	w.conn.SetWriteDeadline(time.Now().Add(windowPatience))
	w.conn.WriteJSON(n)
}

func (w *window) show(frame []byte) error {
	w.writing.Lock()
	defer w.writing.Unlock()
	w.conn.SetWriteDeadline(time.Now().Add(windowPatience))
	return w.conn.WriteMessage(websocket.BinaryMessage, frame)
}

func serveWindow(conn *websocket.Conn) {
	defer conn.Close()
	conn.SetReadLimit(4096)
	w := &window{conn: conn}
	tell, show := w.tell, w.show

	var current *car
	unplug := func() {
		if current != nil {
			current.close()
			current = nil
		}
	}
	defer func() { unplug() }()

	for {
		var o order
		if conn.ReadJSON(&o) != nil {
			return
		}
		switch o.Do {
		case "plug in":
			unplug()
			c, err := findAndPlugIn(o)
			if err != nil {
				tell(news{State: stateOf(err), Detail: err.Error()})
				continue
			}
			current = c
			tell(news{State: "connected", Width: c.Width, Height: c.Height})
			go func() {
				err := c.frames(show)
				c.close()
				tell(news{State: "ended", Detail: err.Error()})
			}()
		case "unplug":
			if current != nil {
				current.unplug()
				current = nil
			}
		case "touch":
			if current != nil {
				current.touch(o.Kind, o.X, o.Y)
			}
		case "speed":
			if current != nil {
				current.setSpeed(o.Kmh)
			}
		case "zoom":
			if current != nil {
				current.zoom(o.AtX, o.AtY, o.Bigger)
			}
		case "key":
			if current != nil && isKey(o.Key) {
				current.key(o.Key)
			}
		case "key frame":
			if current != nil {
				current.needKeyFrame()
			}
		}
	}
}

func isKey(name string) bool {
	switch name {
	case "HOME", "BACK", "PLAY", "NEXT", "PREVIOUS":
		return true
	}
	return false
}

func findAndPlugIn(o order) (*car, error) {
	phones := []string{o.Address}
	if o.Address == "" {
		phones = findPhones()
	} else if net.ParseIP(o.Address) == nil {
		return nil, errNoPhone
	}
	err := errNoPhone
	for _, phone := range phones {
		c, problem := plugIn(phone, o.Code, o.Width, o.Height, o.Sharp)
		if problem == nil {
			return c, nil
		}
		err = problem
	}
	return nil, err
}

func stateOf(err error) string {
	switch {
	case errors.Is(err, errWrongCode):
		return "wrong code"
	case errors.Is(err, errNoPhone):
		return "no phone"
	}
	return "problem"
}
