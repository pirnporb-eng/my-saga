package main

import (
	"bufio"
	"net"
	"net/netip"
	"strings"
	"sync"
	"time"
)

const helloPort = "10923"

// findPhones knocks on every address of the computer's own networks. The phone answers with "MYSAGA".
// The computer always calls the phone, never the other way round, so the Windows firewall has nothing to ask.
func findPhones() []string {
	addresses := []string{"127.0.0.1"} // a phone on a USB cable, through adb forward
	for _, own := range ownAddresses() {
		addresses = append(addresses, neighbours(own)...)
	}
	var found []string
	var lock sync.Mutex
	var wait sync.WaitGroup
	gate := make(chan struct{}, 128)
	for _, address := range addresses {
		wait.Add(1)
		go func() {
			defer wait.Done()
			gate <- struct{}{}
			defer func() { <-gate }()
			if link, _, err := knock(address, 700*time.Millisecond); err == nil {
				link.Close()
				lock.Lock()
				found = append(found, address)
				lock.Unlock()
			}
		}()
	}
	wait.Wait()
	return found
}

func knock(address string, patience time.Duration) (net.Conn, *bufio.Reader, error) {
	link, err := net.DialTimeout("tcp", net.JoinHostPort(address, helloPort), patience)
	if err != nil {
		return nil, nil, err
	}
	link.SetReadDeadline(time.Now().Add(2 * time.Second))
	reader := bufio.NewReader(link)
	hello, err := reader.ReadString('\n')
	if err != nil || !strings.HasPrefix(hello, "MYSAGA") {
		link.Close()
		return nil, nil, net.ErrClosed
	}
	return link, reader, nil
}

func ownAddresses() (own []netip.Addr) {
	all, _ := net.InterfaceAddrs()
	for _, a := range all {
		if prefix, err := netip.ParsePrefix(a.String()); err == nil && prefix.Addr().Is4() && prefix.Addr().IsPrivate() {
			own = append(own, prefix.Addr())
		}
	}
	return own
}

// neighbours are the 253 other addresses that share the first three numbers, which is what a home network uses.
func neighbours(own netip.Addr) (all []string) {
	b := own.As4()
	for last := 1; last < 255; last++ {
		if byte(last) != b[3] {
			all = append(all, netip.AddrFrom4([4]byte{b[0], b[1], b[2], byte(last)}).String())
		}
	}
	return all
}
