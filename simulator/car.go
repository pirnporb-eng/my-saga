package main

import (
	"bufio"
	"encoding/binary"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net"
	"strings"
	"sync"
	"time"
)

// What a CarbitLink car says. See docs/CarbitLink-Protocol.md.
const (
	carToPhone  = 0x10000
	phoneToCar  = 0x20000
	clientInfo  = 0x10010
	heartbeat   = 0x70000000
	configVideo = 0x10
	touchEvent  = 0x20
	stillHere   = 0x40
	startVideo  = 0x70
	nextFrame   = 0x72

	touchUp, touchDown, touchMove = 1, 2, 3

	carBitRate   = 4 << 20          // a real car screen asked for this
	framePause   = time.Second / 75 // and pulled about this often
	biggestFrame = 8 << 20
)

var (
	errWrongCode = errors.New("wrong code")
	errNoPhone   = errors.New("no phone")
)

// car is one plugged-in car. Everything stops when one of its connections stops.
type car struct {
	address       string
	hello         net.Conn
	info, updates net.Conn
	control, data net.Conn
	Width, Height int
	bitRate       uint32

	sending sync.Mutex // hello and control are written from several places
	closing sync.Once
	closed  chan struct{}
}

func plugIn(address, code string, width, height int, sharp bool) (*car, error) {
	hello, reader, err := knock(address, 3*time.Second)
	if err != nil {
		return nil, errNoPhone
	}
	c := &car{address: address, hello: hello, closed: make(chan struct{})}
	hello.SetDeadline(time.Now().Add(10 * time.Second))
	fmt.Fprintf(hello, "CODE %s\n", code)
	answer, err := reader.ReadString('\n')
	if err != nil || !strings.HasPrefix(answer, "OK") {
		c.close()
		if strings.HasPrefix(answer, "NO") {
			return nil, errWrongCode
		}
		return nil, errNoPhone
	}
	hello.SetDeadline(time.Time{})
	fmt.Sscanf(answer, "OK %d %d", &c.Width, &c.Height) // the size of the driver's real car screen
	if width > 0 && height > 0 {
		c.Width, c.Height = width, height
	}
	if c.Width < 320 || c.Height < 200 || c.Width > 4096 || c.Height > 4096 {
		c.Width, c.Height = 1024, 600
	}
	c.bitRate = carBitRate
	if sharp {
		c.sharpen()
	}
	if err := c.connect(); err != nil {
		c.close()
		return nil, err
	}
	go c.watchHello(reader)
	go c.stayAwake()
	return c, nil
}

func (c *car) connect() (err error) {
	for _, line := range []struct {
		conn *net.Conn
		port string
	}{{&c.info, "10922"}, {&c.updates, "10922"}, {&c.control, "10921"}} {
		if *line.conn, err = c.dial(line.port); err != nil {
			return err
		}
	}
	// The first message on a line says what the line is for.
	c.info.Write(pxc(carToPhone, nil))
	about, _ := json.Marshal(map[string]any{
		"HUID": "simulator", "HUName": "My Saga Car Simulator", "carBrand": "Computer",
		"screenType": 0, "supportScreenMirroring": true, "supportScreenTouch": true,
	})
	c.info.Write(pxc(clientInfo, about))
	c.updates.Write(pxc(phoneToCar, nil))
	go c.readPxc(c.info, false)
	go c.readPxc(c.updates, true)

	replies := make(chan uint16, 8)
	go c.readControl(replies)
	c.send(configVideo, videoConfig(c.Width, c.Height, c.bitRate))
	if err := waitFor(replies, configVideo+1); err != nil {
		return err
	}
	c.send(startVideo, nil)
	if err := waitFor(replies, startVideo+1); err != nil {
		return err
	}
	c.data, err = c.dial("10920")
	return err
}

func (c *car) dial(port string) (net.Conn, error) {
	return net.DialTimeout("tcp", net.JoinHostPort(c.address, port), 5*time.Second)
}

func waitFor(replies <-chan uint16, wanted uint16) error {
	late := time.After(10 * time.Second)
	for {
		select {
		case got, ok := <-replies:
			if !ok {
				return io.ErrUnexpectedEOF
			}
			if got == wanted {
				return nil
			}
			if got >= 0x7F00 {
				return fmt.Errorf("the phone refused the video (%x)", got)
			}
		case <-late:
			return errors.New("the phone didn't answer in time")
		}
	}
}

func (c *car) close() {
	c.closing.Do(func() {
		close(c.closed)
		for _, conn := range []net.Conn{c.data, c.control, c.updates, c.info, c.hello} {
			if conn != nil {
				conn.Close()
			}
		}
	})
}

// frames asks for one picture after the other, like the car does.
func (c *car) frames(show func([]byte) error) error {
	head := make([]byte, 4)
	for {
		asked := time.Now()
		if _, err := c.data.Write(message(nextFrame, nil)); err != nil {
			return err
		}
		if _, err := io.ReadFull(c.data, head); err != nil {
			return err
		}
		size := binary.LittleEndian.Uint32(head)
		if size > biggestFrame {
			return fmt.Errorf("a picture of %d bytes can't be right", size)
		}
		if size == 0 {
			continue // nothing on the screen changed
		}
		frame := make([]byte, size)
		if _, err := io.ReadFull(c.data, frame); err != nil {
			return err
		}
		if err := show(frame); err != nil {
			return err
		}
		if isSettings(frame) {
			// The first picture follows right behind the decoder's settings, without another question.
			if _, err := io.ReadFull(c.data, head); err != nil {
				return err
			}
			size = binary.LittleEndian.Uint32(head)
			if size > biggestFrame {
				return fmt.Errorf("a picture of %d bytes can't be right", size)
			}
			frame = make([]byte, size)
			if _, err := io.ReadFull(c.data, frame); err != nil {
				return err
			}
			if err := show(frame); err != nil {
				return err
			}
		}
		time.Sleep(framePause - time.Since(asked))
	}
}

// isSettings is true for a message that holds only the H.264 settings (SPS and PPS) and no picture.
func isSettings(frame []byte) bool {
	found := false
	for i := 0; i+3 < len(frame); i++ {
		if frame[i] == 0 && frame[i+1] == 0 && frame[i+2] == 1 {
			switch frame[i+3] & 31 {
			case 7, 8:
				found = true
			case 1, 5:
				return false
			}
			i += 3
		}
	}
	return found
}

func (c *car) touch(kind, x, y int) {
	body := make([]byte, 10)
	for i, v := range []int{kind, x, y, 0, 0} {
		binary.LittleEndian.PutUint16(body[i*2:], uint16(int16(v)))
	}
	c.send(touchEvent, body)
}

// needKeyFrame gets a complete picture, for when the window lost track.
func (c *car) needKeyFrame() { c.send(startVideo, nil) }

func (c *car) setSpeed(kmh int) { c.say(fmt.Sprintf("SPEED %d", kmh)) }

// zoom has the place on the screen from 0 to 1. A bigger of 1.2 makes the map a fifth bigger.
func (c *car) zoom(x, y, bigger float64) { c.say(fmt.Sprintf("ZOOM %.4f %.4f %.4f", x, y, bigger)) }

func (c *car) key(name string) { c.say("KEY " + name) }

// sharpen asks for the same shape in more points and with less compression, because a computer shows
// the car's small picture much bigger than the car does.
func (c *car) sharpen() {
	c.bitRate = 4 * carBitRate
	if c.Height < 900 && c.Width < 1500 {
		c.Width, c.Height = c.Width*3/2/16*16, c.Height*3/2/16*16
	}
}

func (c *car) unplug() {
	c.say("UNPLUG")
	time.Sleep(300 * time.Millisecond)
	c.close()
}

func (c *car) say(words string) {
	c.sending.Lock()
	defer c.sending.Unlock()
	fmt.Fprintln(c.hello, words)
}

func (c *car) send(kind uint16, body []byte) {
	c.sending.Lock()
	defer c.sending.Unlock()
	c.control.Write(message(kind, body))
}

func (c *car) stayAwake() {
	tick := time.NewTicker(2 * time.Second)
	defer tick.Stop()
	for {
		select {
		case <-c.closed:
			return
		case <-tick.C:
			c.say("STILL HERE")
			c.send(stillHere, nil)
		}
	}
}

func (c *car) watchHello(reader *bufio.Reader) {
	io.Copy(io.Discard, reader)
	c.close()
}

func (c *car) readControl(replies chan<- uint16) {
	defer close(replies)
	defer c.close()
	head := make([]byte, 8)
	for {
		if _, err := io.ReadFull(c.control, head); err != nil {
			return
		}
		if _, err := io.CopyN(io.Discard, c.control, int64(binary.LittleEndian.Uint16(head[2:]))); err != nil {
			return
		}
		select {
		case replies <- binary.LittleEndian.Uint16(head):
		default: // nobody waits for this one
		}
	}
}

// readPxc reads the phone's messages. On its own line the phone expects every message to be answered.
func (c *car) readPxc(conn net.Conn, answer bool) {
	defer c.close()
	head := make([]byte, 16)
	first := true
	for {
		if _, err := io.ReadFull(conn, head); err != nil {
			return
		}
		command, size := binary.LittleEndian.Uint32(head), binary.LittleEndian.Uint32(head[4:])
		if command^size != binary.LittleEndian.Uint32(head[8:]) || size < 16 {
			return
		}
		if _, err := io.CopyN(io.Discard, conn, int64(size-16)); err != nil {
			return
		}
		if answer && !first {
			conn.Write(pxc(command+1, nil))
		}
		first = false
	}
}

func pxc(command uint32, body []byte) []byte {
	size := uint32(16 + len(body))
	m := binary.LittleEndian.AppendUint32(nil, command)
	m = binary.LittleEndian.AppendUint32(m, size)
	m = binary.LittleEndian.AppendUint32(m, command^size)
	m = binary.LittleEndian.AppendUint32(m, 0)
	return append(m, body...)
}

func message(kind uint16, body []byte) []byte {
	m := binary.LittleEndian.AppendUint16(nil, kind)
	m = binary.LittleEndian.AppendUint16(m, uint16(len(body)))
	m = append(m, 0, 0, 0, 0)
	return append(m, body...)
}

func videoConfig(width, height int, bitRate uint32) []byte {
	b := binary.LittleEndian.AppendUint16(nil, uint16(width))
	b = binary.LittleEndian.AppendUint16(b, uint16(height))
	b = binary.LittleEndian.AppendUint32(b, 0) // pictures a second: 0 means the car asks for each one
	b = binary.LittleEndian.AppendUint32(b, 2) // the encoder a real car asked for
	b = binary.LittleEndian.AppendUint32(b, 2) // H.264
	b = append(b, 0, 0, 0, 0)                  // quality limits, not used
	b = binary.LittleEndian.AppendUint32(b, bitRate)
	return append(b, 0, 0, 1, 0, 0, 0, 0, 0) // landscape
}
