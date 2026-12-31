package com.flashticket.application.port.out.queue;

import com.flashticket.domain.queue.QueueEntry;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;

/**
 * 대기열 저장소 포트.
 *
 * <p>한 이벤트의 사용자는 대기 중이거나, 만료 시각이 있는 통과 상태이거나, 대기열에 없다. 구현체는 각 메서드를 원자적으로 처리해야 하며, 저장소 장애를 "대기열에
 * 없음"이나 "중복 진입"으로 바꾸지 않고 예외로 알려야 한다.
 */
public interface QueueRepositoryPort {

  /** 대기열 맨 뒤에 진입한다. 순서는 시각이 아니라 저장소에 도착한 순서로 정해진다. */
  EnterResult enter(QueueEntry entry);

  /** 사용자의 현재 상태를 조회한다. {@code now}에 이미 만료된 통과 상태는 통과로 보지 않는다. */
  QueueLookup find(Long eventId, Long userId, Instant now);

  /** 대기·통과 상태를 모두 제거한다. 대기열에 없는 사용자면 아무 일도 하지 않는다. */
  void leave(Long eventId, Long userId);

  /**
   * 만료된 통과자를 정리하고, 남은 정원만큼 앞사람부터 통과시킨다.
   *
   * @param eventId 이벤트 ID
   * @param capacity 동시에 통과 상태일 수 있는 최대 인원
   * @param batchSize 한 번에 통과시킬 최대 인원
   * @param now 현재 시각
   * @param ttl 통과 상태 유지 시간
   * @return 이번에 통과한 인원 수
   */
  int admit(Long eventId, int capacity, int batchSize, Instant now, Duration ttl);

  /** 한 번이라도 진입이 있었던 이벤트 ID 목록을 반환한다. */
  Set<Long> getActiveQueueEventIds();

  /** 진입 결과. */
  sealed interface EnterResult {

    /** 새로 진입했다. {@code rank}는 0부터 시작한다. */
    record Entered(long rank) implements EnterResult {}

    /** 이미 대기 중이다. */
    record AlreadyWaiting() implements EnterResult {}

    /** 이미 통과했고 아직 만료되지 않았다. */
    record AlreadyAdmitted() implements EnterResult {}
  }

  /** 상태 조회 결과. */
  sealed interface QueueLookup {

    /** 대기 중이다. {@code rank}는 0부터 시작한다. */
    record Waiting(long rank, long totalWaiting) implements QueueLookup {}

    /** 통과했고 아직 만료되지 않았다. */
    record Admitted() implements QueueLookup {}

    /** 대기열에 없다. 통과 후 만료된 경우도 포함한다. */
    record Absent() implements QueueLookup {}
  }
}
