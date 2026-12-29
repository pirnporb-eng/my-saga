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

func serveWindow(conn *websocket.Conn) {
	defer conn.Close()
	conn.SetReadLimit(4096)
	var writing sync.Mutex
	tell := func(n news) {
		writing.Lock()
		defer writing.Unlock()
		conn.WriteJSON(n)
	}
	show := func(frame []byte) error {
		writing.Lock()
		defer writing.Unlock()
		conn.SetWriteDeadline(time.Now().Add(10 * time.Second))
		return conn.WriteMessage(websocket.BinaryMessage, frame)
	}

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
