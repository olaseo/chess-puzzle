# 대국 분석 전술 이름 점검 (2026-12-20)

대국 분석이 붙이는 전술 이름(놓친 전술·허용한 전술·좋은 수)이 "엔진 수순에서 실제로 얻는 기물을 그 전술이 노리는가"를 센다.
결과·판단은 docs/VERIFICATION.md·DECISIONS.md "대국 분석의 전술 이름" (2026-12-20).

기준: 감지된 전술마다 노리는 칸(포크 대상, 새 핀의 묶인·뒤 기물, 스큐어 앞·뒤, 새로 열린 줄의 목표, 공짜 기물 칸)을 구하고,
그 기물(폰·킹 제외)이 12반수 안에 내 쪽에게 잡히면 "얻음". 교환도 얻음으로 세고(상한에 가까움) 폰 이득은 못 센다 → 떨어진 사례는 손으로 본다.

```bash
cd backend && ./gradlew bootJar
java -jar build/libs/chess-puzzle-backend-0.1.0.jar --review.cache-dir=/tmp/rc --profile.dir= &
curl -s "localhost:8080/api/games?platform=CHESSCOM&username=<아이디>&max=50" -o /tmp/games.json
cd ../experiments/tactic_label_audit
node run_reviews.mjs /tmp/games.json /tmp/reviews.json            # 분석 (엔진 분석은 /tmp/rc에 저장됨)
node extract.mjs /tmp/reviews.json O /tmp/rc > /tmp/inst.tsv        # 전술 이름이 붙은 수 + 엔진 수순 전체(저장분)
javac -d /tmp/ta -cp ../../backend/build/classes/java/main TacticAudit.java
java -cp /tmp/ta:../../backend/build/classes/java/main com.chesspuzzle.grading.TacticAudit < /tmp/inst.tsv > /tmp/audit.tsv
python3 tally.py /tmp/audit.tsv
```
TacticAudit은 감지기의 패키지 내부(pins·skewers)를 쓰므로 패키지 `com.chesspuzzle.grading`으로 컴파일한다. 진단 전용.
