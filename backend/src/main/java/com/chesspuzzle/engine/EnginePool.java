package com.chesspuzzle.engine;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/**
 * Stockfish 프로세스 풀. 동시 분석 개수를 poolSize로 제한하고,
 * 빈 엔진이 acquireTimeoutMs 안에 나오지 않으면 EngineUnavailableException(→ 503).
 * 프로세스는 처음 필요할 때 만들고, 오류가 난 프로세스는 버린 뒤 다음 요청에서 새로 만든다.
 */
@Component
public class EnginePool {
    private static final Logger log = LoggerFactory.getLogger(EnginePool.class);

    private final EngineProperties props;
    private final Semaphore permits;
    private final Queue<UciEngine> idle = new ConcurrentLinkedQueue<>();
    private volatile boolean closed;

    public EnginePool(EngineProperties props) {
        this.props = props;
        this.permits = new Semaphore(props.poolSize(), true);
    }

    public EngineProperties properties() {
        return props;
    }

    public <T> T withEngine(Function<UciEngine, T> work) {
        if (closed) throw new EngineUnavailableException("엔진 풀이 종료되었습니다");
        try {
            if (!permits.tryAcquire(props.acquireTimeoutMs(), TimeUnit.MILLISECONDS)) {
                throw new EngineUnavailableException("모든 엔진이 사용 중입니다. 잠시 후 다시 시도하세요");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EngineUnavailableException("엔진 대기 중 인터럽트", e);
        }
        UciEngine engine = null;
        boolean broken = false;
        try {
            engine = idle.poll();
            if (engine != null && !engine.isAlive()) {
                engine.close();
                engine = null;
            }
            if (engine == null) {
                engine = new UciEngine(props.path(), props.hashMb());
            } else {
                engine.newGame();
            }
            return work.apply(engine);
        } catch (EngineUnavailableException e) {
            broken = true; // 시간 초과·프로세스 종료 등: 상태를 믿을 수 없으므로 폐기
            throw e;
        } finally {
            if (engine != null) {
                if (!broken && !closed) {
                    idle.add(engine);
                } else {
                    if (broken) log.warn("엔진 오류로 프로세스를 폐기합니다");
                    engine.close();
                }
            }
            permits.release();
        }
    }

    @PreDestroy
    public void shutdown() {
        closed = true;
        UciEngine e;
        while ((e = idle.poll()) != null) e.close();
    }
}
