package main

import (
	"os"
	"os/exec"
	"path/filepath"
)

// openWindow uses Edge or Chrome, because both can show the phone's video. Edge is part of Windows.
func openWindow(url string) {
	for _, folder := range []string{"ProgramFiles(x86)", "ProgramFiles", "LocalAppData"} {
		for _, browser := range []string{`Microsoft\Edge\Application\msedge.exe`, `Google\Chrome\Application\chrome.exe`} {
			path := filepath.Join(os.Getenv(folder), browser)
			if _, err := os.Stat(path); err == nil {
				if exec.Command(path, "--app="+url, "--window-size=1240,860").Start() == nil {
					return
				}
			}
		}
	}
	exec.Command("rundll32", "url.dll,FileProtocolHandler", url).Start()
}
