//go:build !windows

package main

import "fmt"

func openWindow(url string) { fmt.Println("Open this page in Chrome:", url) }
