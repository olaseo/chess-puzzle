//go:build !windows

package main

import (
	"errors"
	"os/exec"
	"runtime"
)

func setupConsole() {}

func startDockerDesktop() error {
	if runtime.GOOS == "darwin" {
		return exec.Command("open", "-a", "Docker").Run()
	}
	return errors.New("이 운영체제에서는 Docker를 자동으로 켜지 않습니다")
}

func openBrowser(url string) error {
	if runtime.GOOS == "darwin" {
		return exec.Command("open", url).Start()
	}
	return exec.Command("xdg-open", url).Start()
}
