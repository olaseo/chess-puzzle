//go:build windows

package main

import (
	"context"
	"errors"
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"syscall"
)

// 한글이 깨지지 않게 콘솔 출력을 UTF-8로 (옛 콘솔 기본값은 CP949)
func setupConsole() {
	syscall.NewLazyDLL("kernel32.dll").NewProc("SetConsoleOutputCP").Call(65001)
}

// Docker Desktop 켜기: 실행 파일을 찾아 켜고, 못 찾으면 `docker desktop start`(Docker Desktop 새 버전의 명령)를 시도
func startDockerDesktop() error {
	dockerPath, _ := exec.LookPath("docker")
	if dockerPath != "" {
		if real, err := filepath.EvalSymlinks(dockerPath); err == nil {
			dockerPath = real
		}
	}
	tried := dockerDesktopCandidates(dockerPath, os.Getenv)
	for _, p := range tried {
		if _, err := os.Stat(p); err == nil {
			fmt.Println("켜는 중:", p)
			return exec.Command(p).Start()
		}
	}
	fmt.Println("Docker Desktop 실행 파일을 찾지 못해 `docker desktop start`를 시도합니다...")
	ctx, cancel := context.WithTimeout(context.Background(), dockerWait)
	defer cancel()
	cmd := exec.CommandContext(ctx, "docker", "desktop", "start")
	cmd.Stdout, cmd.Stderr = os.Stdout, os.Stderr
	if err := cmd.Run(); err == nil {
		return nil
	}
	return errors.New("Docker Desktop 실행 파일을 찾지 못했고 `docker desktop start`도 실패함. 찾아본 곳: " + strings.Join(tried, ", "))
}

func openBrowser(url string) error {
	return exec.Command("rundll32", "url.dll,FileProtocolHandler", url).Start()
}
