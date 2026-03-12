package com.flashticket.adapter.out.id;

import com.flashticket.application.port.out.IdGeneratorPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Snowflake 스타일 64비트 유일 ID 생성기.
 *
 * <p>1bit 미사용 + 41bit 타임스탬프(ms) + 10bit 워커ID + 12bit 시퀀스. 분산 환경에서 워커ID만 다르게
 * 주면 노드 간 충돌 없이 시간순 정렬 가능한 ID를 생성한다.
 */
@Component
public class SnowflakeIdGenerator implements IdGeneratorPort {

  private static final long EPOCH_MS = 1609459200000L; // 2021-01-01 00:00:00 UTC
  private static final int WORKER_BITS = 10;
  private static final int SEQUENCE_BITS = 12;
  private static final long WORKER_SHIFT = SEQUENCE_BITS;
  private static final long TIMESTAMP_SHIFT = SEQUENCE_BITS + WORKER_BITS;
  private static final long TIMESTAMP_MASK = (1L << 41) - 1;
  private static final long WORKER_MASK = (1L << WORKER_BITS) - 1;
  private static final long SEQUENCE_MASK = (1L << SEQUENCE_BITS) - 1;

  private final long workerId;
  private long lastTimestampMs = -1L;
  private long sequence = 0L;

  /**
   * 워커 ID를 설정값으로 주입받는다. 미설정 시 0.
   *
   * @param workerId 워커/노드 식별자 (0–1023)
   */
  public SnowflakeIdGenerator(
      @Value("${app.id-generator.worker-id:0}") long workerId) {
    if (workerId < 0 || workerId > WORKER_MASK) {
      throw new IllegalArgumentException("workerId must be in [0, " + WORKER_MASK + "]");
    }
    this.workerId = workerId & WORKER_MASK;
  }

  @Override
  public synchronized long nextId() {
    long now = System.currentTimeMillis();
    if (now < lastTimestampMs) {
      throw new IllegalStateException("clock moved backwards");
    }
    if (now == lastTimestampMs) {
      sequence = (sequence + 1) & SEQUENCE_MASK;
      if (sequence == 0) {
        now = waitNextMillis(lastTimestampMs);
        lastTimestampMs = now;
      }
    } else {
      sequence = 0L;
      lastTimestampMs = now;
    }
    long timestampPart = ((now - EPOCH_MS) & TIMESTAMP_MASK) << TIMESTAMP_SHIFT;
    long workerPart = (this.workerId & WORKER_MASK) << WORKER_SHIFT;
    return timestampPart | workerPart | (sequence & SEQUENCE_MASK);
  }

  private static long waitNextMillis(long lastMs) {
    long now = System.currentTimeMillis();
    while (now <= lastMs) {
      now = System.currentTimeMillis();
    }
    return now;
  }
}
