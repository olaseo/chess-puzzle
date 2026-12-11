//go:build windows

package main

import (
	"errors"
	"os"
	"os/exec"
	"path/filepath"
	"syscall"
)

// 한글이 깨지지 않게 콘솔 출력을 UTF-8로 (옛 콘솔 기본값은 CP949)
func setupConsole() {
	syscall.NewLazyDLL("kernel32.dll").NewProc("SetConsoleOutputCP").Call(65001)
}

func startDockerDesktop() error {
	for _, base := range []string{os.Getenv("ProgramFiles"), os.Getenv("ProgramW6432"), os.Getenv("LOCALAPPDATA")} {
		if base == "" {
			continue
		}
		for _, rel := range []string{`Docker\Docker\Docker Desktop.exe`, `Programs\Docker\Docker\Docker Desktop.exe`} {
			p := filepath.Join(base, rel)
			if _, err := os.Stat(p); err == nil {
				return exec.Command(p).Start()
			}
		}
	}
	return errors.New("Docker Desktop.exe를 찾지 못함")
}

func openBrowser(url string) error {
	return exec.Command("rundll32", "url.dll,FileProtocolHandler", url).Start()
}
