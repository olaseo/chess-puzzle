package com.chesspuzzle.engine;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Stockfish 프로세스 하나를 UCI로 다룬다. 한 번에 한 스레드만 사용해야 한다 (EnginePool이 보장).
 * 출력은 별도 스레드가 큐에 넣고, 읽을 때마다 마감 시간을 둬서 엔진이 멈춰도 요청이 영원히 막히지 않게 한다.
 */
public class UciEngine implements AutoCloseable {
    private static final long HANDSHAKE_TIMEOUT_MS = 5_000;
    /** 분석 시간 외에 bestmove를 기다려 주는 여유 시간. */
    private static final long GRACE_MS = 3_000;
    private static final String EOF = "\u0000EOF";

    private final Process process;
    private final Writer in;
    private final BlockingQueue<String> out = new LinkedBlockingQueue<>();
    private int currentMultiPv = 1;

    public UciEngine(String path, int hashMb) {
        try {
            process = new ProcessBuilder(path).redirectErrorStream(true).start();
        } catch (IOException e) {
            throw new EngineUnavailableException("Stockfish를 실행할 수 없습니다: " + path, e);
        }
        in = new OutputStreamWriter(process.getOutputStream(), StandardCharsets.US_ASCII);
        Thread reader = new Thread(this::pump, "uci-reader-" + process.pid());
        reader.setDaemon(true);
        reader.start();

        try {
            send("uci");
            readUntil("uciok", HANDSHAKE_TIMEOUT_MS);
            send("setoption name Threads value 1");
            send("setoption name Hash value " + hashMb);
            send("setoption name MultiPV value 1");
            newGame();
        } catch (RuntimeException e) {
            process.destroyForcibly();
            throw e;
        }
    }

    private void pump() {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.US_ASCII))) {
            String line;
            while ((line = r.readLine()) != null) out.add(line);
        } catch (IOException ignored) {
            // 프로세스 종료
        } finally {
            out.add(EOF);
        }
    }

    /** 해시 등 이전 분석 상태를 지워 요청마다 결과가 덜 흔들리게 한다. */
    public void newGame() {
        send("ucinewgame");
        send("isready");
        readUntil("readyok", HANDSHAKE_TIMEOUT_MS);
    }

    /** fen에서 moves를 둔 포지션의 합법수 (go perft 1 이용). */
    public List<String> legalMoves(String fen, List<String> moves) {
        setPosition(fen, moves);
        send("go perft 1");
        List<String> legal = new ArrayList<>();
        long deadline = System.currentTimeMillis() + HANDSHAKE_TIMEOUT_MS;
        while (true) {
            String line = next(deadline);
            if (line.startsWith("Nodes searched")) return legal;
            int colon = line.indexOf(':');
            if (colon > 0 && line.substring(colon + 1).trim().matches("\\d+")) {
                legal.add(line.substring(0, colon).trim());
            }
        }
    }

    /**
     * fen에서 moves를 둔 포지션을 MultiPV 분석. movetimeMs는 시간 상한, nodes는 탐색 노드 한도(0이면 시간만).
     * 둘 다 주면 Stockfish는 먼저 닿는 쪽에서 멈춘다 (search.cpp check_time).
     */
    public Analysis analyse(String fen, List<String> moves, int multiPv, long movetimeMs, long nodes) {
        if (multiPv != currentMultiPv) {
            send("setoption name MultiPV value " + multiPv);
            currentMultiPv = multiPv;
        }
        setPosition(fen, moves);
        send(goCommand(movetimeMs, nodes));

        Map<Integer, PvLine> latest = new TreeMap<>();
        long[] nodesTime = {-1, -1};
        long deadline = System.currentTimeMillis() + movetimeMs + GRACE_MS;
        while (true) {
            String line = next(deadline);
            if (line.startsWith("bestmove")) {
                String[] t = line.split("\\s+");
                String best = t.length > 1 && !t[1].equals("(none)") ? t[1] : null;
                return new Analysis(List.copyOf(latest.values()), best, nodesTime[0], nodesTime[1]);
            }
            if (line.startsWith("info ") && !line.startsWith("info string")) {
                readNodesTime(line, nodesTime);
                PvLine pv = parseInfo(line);
                if (pv != null) latest.put(pv.rank(), pv);
            }
        }
    }

    /** 분석 명령. nodes > 0이면 노드 한도와 시간 상한을 함께 건다. */
    static String goCommand(long movetimeMs, long nodes) {
        return nodes > 0 ? "go nodes " + nodes + " movetime " + movetimeMs : "go movetime " + movetimeMs;
    }

    /** info 줄에 nodes·time이 있으면 nodesTime[0]·[1]에 덮어쓴다 (마지막 값이 탐색 전체). */
    static void readNodesTime(String line, long[] nodesTime) {
        String[] t = line.split("\\s+");
        for (int i = 1; i + 1 < t.length; i++) {
            if (t[i].equals("pv")) return;
            if (t[i].equals("nodes")) nodesTime[0] = Long.parseLong(t[i + 1]);
            else if (t[i].equals("time")) nodesTime[1] = Long.parseLong(t[i + 1]);
        }
    }

    /** "info ... multipv k score cp X ... pv m1 m2" 파싱. 경계값(lowerbound/upperbound) 줄은 무시. */
    static PvLine parseInfo(String line) {
        String[] t = line.split("\\s+");
        int rank = 1;
        Score score = null;
        List<String> pv = null;
        for (int i = 1; i < t.length; i++) {
            switch (t[i]) {
                case "multipv" -> rank = Integer.parseInt(t[++i]);
                case "score" -> {
                    String kind = t[++i];
                    int v = Integer.parseInt(t[++i]);
                    score = kind.equals("mate") ? Score.mateIn(v) : Score.centipawns(v);
                    if (i + 1 < t.length && (t[i + 1].equals("lowerbound") || t[i + 1].equals("upperbound"))) {
                        return null;
                    }
                }
                case "pv" -> {
                    pv = List.copyOf(Arrays.asList(t).subList(i + 1, t.length));
                    i = t.length;
                }
                default -> {
                    // 다른 필드 무시
                }
            }
        }
        if (score == null) return null;
        return new PvLine(rank, score, pv == null ? List.of() : pv);
    }

    private void setPosition(String fen, List<String> moves) {
        send("position fen " + fen + (moves.isEmpty() ? "" : " moves " + String.join(" ", moves)));
    }

    private void send(String cmd) {
        try {
            in.write(cmd + "\n");
            in.flush();
        } catch (IOException e) {
            throw new EngineUnavailableException("엔진에 명령을 보낼 수 없습니다", e);
        }
    }

    private void readUntil(String prefix, long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (!next(deadline).startsWith(prefix)) {
            // 원하는 줄까지 버림
        }
    }

    private String next(long deadline) {
        try {
            long wait = deadline - System.currentTimeMillis();
            String line = wait > 0 ? out.poll(wait, TimeUnit.MILLISECONDS) : null;
            if (line == null) throw new EngineUnavailableException("엔진 응답 시간 초과");
            if (line.equals(EOF)) {
                out.add(EOF);
                throw new EngineUnavailableException("엔진 프로세스가 종료되었습니다");
            }
            return line;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EngineUnavailableException("엔진 대기 중 인터럽트", e);
        }
    }

    public boolean isAlive() {
        return process.isAlive();
    }

    @Override
    public void close() {
        try {
            send("quit");
            if (!process.waitFor(1, TimeUnit.SECONDS)) process.destroyForcibly();
        } catch (RuntimeException | InterruptedException e) {
            process.destroyForcibly();
        }
    }
}
