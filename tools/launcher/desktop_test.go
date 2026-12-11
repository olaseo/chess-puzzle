package main

import (
	"path/filepath"
	"reflect"
	"testing"
)

func envOf(m map[string]string) func(string) string {
	return func(k string) string { return m[k] }
}

// 경로 구분자는 실행하는 OS를 따르므로 filepath.Join으로 기대값을 만든다 (Windows에서는 \, 여기서는 /)
func TestCandidatesFromDockerPathComeFirst(t *testing.T) {
	install := filepath.Join("U", "AppData", "Local", "Programs", "DockerDesktop")
	docker := filepath.Join(install, "resources", "bin", "docker.exe")
	got := dockerDesktopCandidates(docker, envOf(map[string]string{
		"ProgramFiles": "PF", "LOCALAPPDATA": filepath.Join("U", "AppData", "Local"),
	}))
	want := []string{
		filepath.Join(install, "Docker Desktop.exe"), // docker 위치에서 거슬러 올라감
		filepath.Join("PF", "Docker", "Docker", "Docker Desktop.exe"),
		// 1번과 같은 경로(사용자별 설치 기본 위치)는 한 번만
		filepath.Join("U", "AppData", "Local", "Programs", "Docker", "Docker", "Docker Desktop.exe"),
		filepath.Join("U", "AppData", "Local", "Docker", "Docker Desktop.exe"),
	}
	if !reflect.DeepEqual(got, want) {
		t.Fatalf("got %q\nwant %q", got, want)
	}
}

func TestDockerOutsideResourcesBinIsIgnored(t *testing.T) {
	// 새 버전은 docker를 ProgramData\DockerDesktop\version-bin 에 링크하기도 함 → 거슬러 올라가지 않음
	got := dockerDesktopCandidates(filepath.Join("PD", "DockerDesktop", "version-bin", "docker.exe"), envOf(map[string]string{"ProgramFiles": "PF"}))
	want := []string{filepath.Join("PF", "Docker", "Docker", "Docker Desktop.exe")}
	if !reflect.DeepEqual(got, want) {
		t.Fatalf("got %q want %q", got, want)
	}
}

func TestNoDockerNoEnv(t *testing.T) {
	if got := dockerDesktopCandidates("", envOf(nil)); len(got) != 0 {
		t.Fatalf("got %q", got)
	}
}
