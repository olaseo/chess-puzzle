// chess-puzzle 업데이트: 더블클릭 한 번으로 PC의 저장소를 최신 main으로 (`git checkout main` + `git pull --ff-only`).
// 표준 라이브러리만 쓴다. 빌드: tools/updater/build.sh (저장소 루트의 chess-puzzle-update.exe)
//
// 안전장치:
//   - 커밋 안 된 수정(추적 중인 파일)이 있으면 아무것도 바꾸지 않고 멈춘다 (지우거나 덮어쓰지 않음)
//   - fast-forward만 (PC에서 따로 커밋한 것이 있으면 합치지 않고 멈춤)
//   - Windows는 실행 중인 exe 파일을 잠그므로, 이 exe 자신이 업데이트될 수 있게 임시 폴더 복사본으로 다시 실행한다
package main

import (
	"bufio"
	"bytes"
	"errors"
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
)

const branch = "main"

// 저장소에 커밋된 실행 파일 (git이 모르는 같은 이름 파일이 있으면 pull 전에 비켜 둠)
var ownExes = []string{"chess-puzzle-start.exe", "chess-puzzle-update.exe"}

func main() {
	setupConsole()
	dir, relaunched := relaunchFromTemp() // Windows: 원본 exe 잠금을 풀기 위해 복사본으로 다시 실행 (그때 이 프로세스는 끝남)
	fmt.Println("=== 체스 퍼즐 업데이트 ===")
	err := run(dir)
	cleanupTemp(relaunched)
	fmt.Println()
	if err != nil {
		fmt.Println("[실패]", err)
	}
	fmt.Print("Enter를 누르면 창이 닫힙니다...")
	bufio.NewReader(os.Stdin).ReadString('\n')
	if err != nil {
		os.Exit(1)
	}
}

func run(dir string) error {
	if dir == "" {
		var err error
		if dir, err = repoDir(); err != nil {
			return err
		}
	}
	fmt.Println("저장소 폴더:", dir)
	if _, err := exec.LookPath("git"); err != nil {
		return errors.New("git 명령을 찾을 수 없습니다. Git for Windows를 설치하세요: https://git-scm.com/download/win")
	}
	git := func(args ...string) (string, error) { return gitOut(dir, args...) }

	// 1. 커밋 안 된 수정 확인 (새로 만든 파일은 상관없음 — git이 건드리지 않음)
	changed, err := git("status", "--porcelain", "--untracked-files=no")
	if err != nil {
		return fmt.Errorf("git status 실패: %v", err)
	}
	if strings.TrimSpace(changed) != "" {
		return fmt.Errorf("이 PC에서 고친 파일이 있어 업데이트하지 않았습니다 (고친 내용을 지우지 않기 위해):\n%s\n"+
			"필요 없는 수정이면 저장소 폴더에서 `git restore <파일>`로 되돌린 뒤 다시 실행하세요", indent(changed))
	}

	// 2. main으로
	cur, err := git("rev-parse", "--abbrev-ref", "HEAD")
	if err != nil {
		return fmt.Errorf("현재 브랜치를 알 수 없습니다: %v", err)
	}
	if cur != branch {
		fmt.Printf("브랜치 %s → %s\n", cur, branch)
		if err := gitRun(dir, "checkout", branch); err != nil {
			return fmt.Errorf("git checkout %s 실패 (위 메시지 확인)", branch)
		}
	}

	// 3. 대화로 받아 직접 넣어 둔 실행기 exe(git이 모르는 파일)가 있으면 저장소의 것과 부딪혀 pull이 실패함 → 이름을 바꿔 비켜 둠
	for _, name := range ownExes {
		if _, err := os.Stat(filepath.Join(dir, name)); err != nil {
			continue
		}
		if _, err := git("ls-files", "--error-unmatch", name); err == nil {
			continue // git이 관리하는 파일 → pull이 바꿈
		}
		old := filepath.Join(dir, name+".old")
		os.Remove(old)
		if err := os.Rename(filepath.Join(dir, name), old); err != nil {
			return fmt.Errorf("%s를 비켜 두지 못했습니다 (%v). 직접 지우거나 다른 이름으로 바꾼 뒤 다시 실행하세요", name, err)
		}
		fmt.Printf("직접 넣어 둔 %s → %s.old 로 이름을 바꿈 (저장소의 것으로 받기 위해)\n", name, name)
	}

	// 4. 받기 (fast-forward만)
	before, _ := git("rev-parse", "HEAD")
	fmt.Println("\n> git pull --ff-only")
	if err := gitRun(dir, "pull", "--ff-only", "origin", branch); err != nil {
		return errors.New("git pull 실패. 인터넷 연결을 확인하세요. 'Not possible to fast-forward'면 이 PC에서 따로 커밋한 것이 있는 것이니 알려 주세요")
	}
	after, _ := git("rev-parse", "HEAD")

	// 5. 결과
	fmt.Println()
	if before == after {
		fmt.Println("이미 최신입니다.")
		return nil
	}
	log, _ := git("log", "--oneline", "--no-merges", before+".."+after)
	fmt.Println("업데이트 완료. 새로 받은 변경:")
	fmt.Println(indent(log))
	fmt.Println("\n서버에 반영하려면 chess-puzzle-start.exe를 실행하세요 (코드가 바뀌었으면 다시 빌드하느라 몇 분 걸립니다).")
	return nil
}

// exe가 있는 폴더(또는 현재 폴더) 중 .git과 docker-compose.yml이 함께 있는 곳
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
		if isRepo(d) {
			return d, nil
		}
	}
	return "", errors.New("chess-puzzle 저장소를 찾을 수 없습니다. 이 exe를 저장소 폴더(docker-compose.yml과 .git이 있는 곳)에 두고 실행하세요")
}

func isRepo(d string) bool {
	_, e1 := os.Stat(filepath.Join(d, ".git"))
	_, e2 := os.Stat(filepath.Join(d, "docker-compose.yml"))
	return e1 == nil && e2 == nil
}

func gitOut(dir string, args ...string) (string, error) {
	cmd := exec.Command("git", args...)
	cmd.Dir = dir
	var out, errb bytes.Buffer
	cmd.Stdout, cmd.Stderr = &out, &errb
	if err := cmd.Run(); err != nil {
		return "", fmt.Errorf("%v %s", err, strings.TrimSpace(errb.String()))
	}
	return strings.TrimRight(out.String(), "\r\n"), nil
}

// 출력을 창에 그대로 (진행 상황·오류 메시지를 사용자가 보게)
func gitRun(dir string, args ...string) error {
	cmd := exec.Command("git", args...)
	cmd.Dir = dir
	cmd.Stdin, cmd.Stdout, cmd.Stderr = os.Stdin, os.Stdout, os.Stderr
	return cmd.Run()
}

func indent(s string) string {
	lines := strings.Split(strings.TrimRight(s, "\r\n"), "\n")
	for i, l := range lines {
		lines[i] = "  " + l
	}
	return strings.Join(lines, "\n")
}
