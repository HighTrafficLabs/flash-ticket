package com.flashticket.application.port.out.queue;

import com.flashticket.domain.queue.QueueEntry;
import com.flashticket.domain.queue.QueuePosition;
import java.util.List;
import java.util.Optional;

/**
 * 대기열 영속성 포트.
 *
 * <p>Redis Sorted Set 기반 대기열 관리를 추상화한다.
 */
public interface QueueRepositoryPort {

  /** 대기열에 진입한다. 이미 존재하면 false 반환. */
  boolean enter(QueueEntry entry);

  /** 대기열에서 순번을 조회한다. 없으면 빈 Optional. */
  Optional<QueuePosition> getPosition(Long eventId, Long userId);

  /** 대기열에서 이탈한다. */
  void leave(Long eventId, Long userId);

  /** 대기열 상위 N명을 통과(ELIGIBLE) 대상으로 가져온다. */
  List<QueueEntry> pollTopN(Long eventId, int count);

  /** 대기열 전체 대기 인원을 조회한다. */
  long countWaiting(Long eventId);

  /** 사용자가 대기열에 있는지 확인한다. */
  boolean isInQueue(Long eventId, Long userId);
}
