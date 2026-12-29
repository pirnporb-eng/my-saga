package main

import (
	"bytes"
	"net/netip"
	"testing"
)

func TestMessagesLookLikeTheCars(t *testing.T) {
	if got, want := pxc(0x10000, []byte{9}), []byte{0, 0, 1, 0, 17, 0, 0, 0, 17, 0, 1, 0, 0, 0, 0, 0, 9}; !bytes.Equal(got, want) {
		t.Errorf("pxc: %v", got)
	}
	if got, want := message(0x72, nil), []byte{0x72, 0, 0, 0, 0, 0, 0, 0}; !bytes.Equal(got, want) {
		t.Errorf("message: %v", got)
	}
	if got := len(videoConfig(1024, 600, carBitRate)); got != 32 {
		t.Errorf("video config is %d bytes", got)
	}
}

func TestTellsSettingsFromPictures(t *testing.T) {
	settings := []byte{0, 0, 0, 1, 0x67, 1, 2, 3, 0, 0, 0, 1, 0x68, 4}
	if !isSettings(settings) || isSettings(append(settings, 0, 0, 1, 0x65, 7)) || isSettings([]byte{0, 0, 0, 1, 0x41, 1}) {
		t.Error("mixed up settings and pictures")
	}
}

func TestLooksOnlyAtTheHomeNetwork(t *testing.T) {
	near := neighbours(netip.MustParseAddr("192.168.1.7"))
	if len(near) != 253 || near[0] != "192.168.1.1" {
		t.Errorf("%d addresses, first %s", len(near), near[0])
	}
}
