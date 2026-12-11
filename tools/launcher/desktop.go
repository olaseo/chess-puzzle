package main

import (
	"path/filepath"
)

// Docker Desktop 실행 파일 후보 (앞에서부터 시도).
//  1. docker 명령 위치에서 거슬러 올라감: <설치 폴더>\resources\bin\docker.exe → <설치 폴더>\Docker Desktop.exe
//     설치 위치를 바꿨거나 사용자 폴더(%LOCALAPPDATA%\Programs\DockerDesktop)에 설치한 경우도 찾는다
//  2. 알려진 설치 위치: Program Files(모든 사용자 설치), %LOCALAPPDATA%\Programs(사용자별 설치)
//
// dockerPath: docker 명령의 실제 경로(없으면 ""), env: 환경 변수 읽기 (테스트에서 바꿔 끼움)
func dockerDesktopCandidates(dockerPath string, env func(string) string) []string {
	var out []string
	seen := map[string]bool{}
	add := func(p string) {
		if p != "" && !seen[p] {
			seen[p] = true
			out = append(out, p)
		}
	}
	if dockerPath != "" {
		bin := filepath.Dir(dockerPath)
		if filepath.Base(bin) == "bin" && filepath.Base(filepath.Dir(bin)) == "resources" {
			add(filepath.Join(filepath.Dir(filepath.Dir(bin)), "Docker Desktop.exe"))
		}
	}
	for _, base := range []string{env("ProgramFiles"), env("ProgramW6432")} {
		if base != "" {
			add(filepath.Join(base, "Docker", "Docker", "Docker Desktop.exe"))
		}
	}
	if local := env("LOCALAPPDATA"); local != "" {
		add(filepath.Join(local, "Programs", "DockerDesktop", "Docker Desktop.exe"))
		add(filepath.Join(local, "Programs", "Docker", "Docker", "Docker Desktop.exe"))
		add(filepath.Join(local, "Docker", "Docker Desktop.exe"))
	}
	return out
}
