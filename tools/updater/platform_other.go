//go:build !windows

package main

// 리눅스·맥은 실행 중인 파일을 바꿀 수 있으므로 다시 실행할 필요 없음
func setupConsole()                    {}
func relaunchFromTemp() (string, bool) { return "", false }
func cleanupTemp(bool)                 {}
