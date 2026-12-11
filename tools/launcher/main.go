// chess-puzzle 실행기: 더블클릭 한 번으로 `docker compose up -d --build` → 서버가 뜨면 브라우저를 연다.
// 표준 라이브러리만 쓴다. 빌드: tools/launcher/build.sh (Windows용 chess-puzzle-start.exe)
//
// 하는 일 (exe가 있는 폴더 = 저장소 루트 기준):
//  1. docker-compose.yml이 있는지 확인
//  2. docker 명령이 있는지 확인, 엔진이 꺼져 있으면 Docker Desktop을 켜고 기다림
//  3. docker compose up -d --build (출력은 이 창에 그대로)
//  4. http://localhost:<포트>/ 가 응답할 때까지 기다림 (포트: .env의 HOST_PORT, 없으면 18080)
//  5. 브라우저로 열기
package main

import (
	"bufio"
	"errors"
	"fmt"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"time"
)

const (
	defaultPort    = "18080"         // docker-compose.yml의 HOST_PORT 기본값과 같게
	dockerWait     = 3 * time.Minute // Docker Desktop이 켜지기를 기다리는 시간
	serverWait     = 3 * time.Minute // 컨테이너가 뜬 뒤 화면이 응답하기를 기다리는 시간
	pollInterval   = 2 * time.Second
	closeDelayOnOK = 5 * time.Second
)

func main() {
	setupConsole()
	fmt.Println("=== 체스 퍼즐 실행기 ===")
	err := run()
	if err != nil {
		fmt.Println()
		fmt.Println("[실패]", err)
		fmt.Println()
		fmt.Print("Enter를 누르면 창이 닫힙니다...")
		bufio.NewReader(os.Stdin).ReadString('\n')
		os.Exit(1)
	}
	fmt.Printf("\n이 창은 %d초 뒤 닫힙니다. 서버는 계속 켜져 있습니다 (끄기: 저장소 폴더에서 docker compose down).\n", int(closeDelayOnOK.Seconds()))
	time.Sleep(closeDelayOnOK)
}

func run() error {
	dir, err := repoDir()
	if err != nil {
		return err
	}
	fmt.Println("저장소 폴더:", dir)

	if _, err := exec.LookPath("docker"); err != nil {
		return errors.New("docker 명령을 찾을 수 없습니다. Docker Desktop을 설치하세요: https://www.docker.com/products/docker-desktop/")
	}
	if err := ensureDocker(); err != nil {
		return err
	}

	fmt.Println("\n> docker compose up -d --build  (처음이거나 코드가 바뀌었으면 몇 분 걸립니다)")
	cmd := exec.Command("docker", "compose", "up", "-d", "--build")
	cmd.Dir = dir
	cmd.Stdout = os.Stdout
	cmd.Stderr = os.Stderr
	if err := cmd.Run(); err != nil {
		return fmt.Errorf("docker compose up이 실패했습니다 (%v). 위 메시지를 확인하세요. 포트가 이미 쓰이면 저장소 폴더의 .env에 HOST_PORT=<다른 포트>를 적으세요", err)
	}

	port := hostPort(dir)
	url := "http://localhost:" + port + "/"
	fmt.Println("\n서버가 응답하기를 기다리는 중:", url)
	if err := waitHTTP(url, serverWait); err != nil {
		return fmt.Errorf("%s 가 %d분 안에 응답하지 않았습니다. 저장소 폴더에서 docker compose logs backend 로 확인하세요", url, int(serverWait.Minutes()))
	}
	fmt.Println("준비 완료:", url)
	if err := openBrowser(url); err != nil {
		fmt.Println("브라우저를 열지 못했습니다. 주소를 직접 여세요:", url)
	}
	return nil
}

// exe가 있는 폴더. docker-compose.yml이 없으면 현재 폴더도 본다 (명령줄에서 실행한 경우).
func repoDir() (string, error) {
	var candidates []string
	if exe, err := os.Executable(); err == nil {
		if real, err := filepath.EvalSymlinks(exe); err == nil {
			exe = real
		}
		candidates = append(candidates, filepath.Dir(exe))
	}
	if wd, err := os.Getwd(); err == nil {
		candidates = append(candidates, wd)
	}
	for _, d := range candidates {
		if _, err := os.Stat(filepath.Join(d, "docker-compose.yml")); err == nil {
			return d, nil
		}
	}
	return "", errors.New("docker-compose.yml을 찾을 수 없습니다. 이 exe를 chess-puzzle 저장소 폴더(docker-compose.yml이 있는 곳)에 두고 실행하세요")
}

func dockerReady() bool {
	cmd := exec.Command("docker", "info")
	cmd.Stdout, cmd.Stderr = nil, nil
	return cmd.Run() == nil
}

func ensureDocker() error {
	if dockerReady() {
		fmt.Println("Docker: 켜져 있음")
		return nil
	}
	fmt.Println("Docker가 꺼져 있습니다. Docker Desktop을 켭니다...")
	if err := startDockerDesktop(); err != nil {
		return fmt.Errorf("Docker Desktop을 켜지 못했습니다 (%v). 직접 켠 뒤 다시 실행하세요", err)
	}
	deadline := time.Now().Add(dockerWait)
	for time.Now().Before(deadline) {
		time.Sleep(pollInterval)
		if dockerReady() {
			fmt.Println("Docker: 켜짐")
			return nil
		}
		fmt.Print(".")
	}
	fmt.Println()
	return fmt.Errorf("Docker가 %d분 안에 켜지지 않았습니다. Docker Desktop 창을 확인한 뒤 다시 실행하세요", int(dockerWait.Minutes()))
}

// 바깥 포트: 저장소의 .env HOST_PORT → 환경 변수 HOST_PORT → 18080 (docker compose와 같은 순서는 아니지만
// compose도 셸 환경 변수가 .env보다 우선이므로, 환경 변수가 있으면 그것을 쓴다)
func hostPort(dir string) string {
	if v := strings.TrimSpace(os.Getenv("HOST_PORT")); v != "" {
		return v
	}
	if v := readEnvFile(filepath.Join(dir, ".env"), "HOST_PORT"); v != "" {
		return v
	}
	return defaultPort
}

func readEnvFile(path, key string) string {
	f, err := os.Open(path)
	if err != nil {
		return ""
	}
	defer f.Close()
	s := bufio.NewScanner(f)
	value := ""
	for s.Scan() {
		line := strings.TrimSpace(strings.TrimPrefix(s.Text(), "\uFEFF")) // 메모장이 붙이는 BOM
		if line == "" || strings.HasPrefix(line, "#") {
			continue
		}
		line = strings.TrimPrefix(line, "export ")
		k, v, ok := strings.Cut(line, "=")
		if !ok || strings.TrimSpace(k) != key {
			continue
		}
		v = strings.TrimSpace(v)
		if i := strings.Index(v, " #"); i >= 0 {
			v = strings.TrimSpace(v[:i])
		}
		value = strings.Trim(v, `"'`)
	}
	return value
}

func waitHTTP(url string, timeout time.Duration) error {
	client := &http.Client{Timeout: 3 * time.Second}
	deadline := time.Now().Add(timeout)
	for time.Now().Before(deadline) {
		res, err := client.Get(url)
		if err == nil {
			res.Body.Close()
			if res.StatusCode == http.StatusOK {
				return nil
			}
		}
		time.Sleep(pollInterval)
	}
	return errors.New("timeout")
}
