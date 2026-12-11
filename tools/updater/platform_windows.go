//go:build windows

package main

import (
	"os"
	"os/exec"
	"path/filepath"
	"syscall"
)

const childEnv = "CHESS_PUZZLE_UPDATER_REPO" // 복사본으로 다시 실행할 때 저장소 폴더를 넘김

func setupConsole() {
	syscall.NewLazyDLL("kernel32.dll").NewProc("SetConsoleOutputCP").Call(65001)
}

// 저장소의 chess-puzzle-update.exe로 실행됐으면: %TEMP%에 복사 → 복사본을 같은 콘솔에서 실행 → 이 프로세스는 끝냄
// (원본 exe 잠금이 풀려 git pull이 이 exe도 새 버전으로 바꿀 수 있음). 복사본이면 (저장소 폴더, true).
// 복사·실행이 안 되면 그냥 여기서 계속한다 (이 exe 자체가 바뀌는 업데이트만 실패할 수 있음).
func relaunchFromTemp() (string, bool) {
	if dir := os.Getenv(childEnv); dir != "" {
		return dir, true
	}
	dir, err := repoDir()
	if err != nil {
		return "", false
	}
	self, err := os.Executable()
	if err != nil {
		return "", false
	}
	data, err := os.ReadFile(self)
	if err != nil {
		return "", false
	}
	tmp := filepath.Join(os.TempDir(), "chess-puzzle-update-run.exe")
	if err := os.WriteFile(tmp, data, 0o755); err != nil {
		return "", false
	}
	cmd := exec.Command(tmp)
	cmd.Env = append(os.Environ(), childEnv+"="+dir)
	cmd.Stdin, cmd.Stdout, cmd.Stderr = os.Stdin, os.Stdout, os.Stderr
	if err := cmd.Start(); err != nil {
		return "", false
	}
	os.Exit(0) // 콘솔 창은 복사본이 붙어 있는 동안 유지됨
	return "", false
}

// 복사본은 자기 자신을 지울 수 없으므로 남겨 둔다 (다음 실행 때 덮어씀)
func cleanupTemp(bool) {}
