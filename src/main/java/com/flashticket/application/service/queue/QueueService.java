package com.flashticket.application.service.queue;

import com.flashticket.application.port.in.event.GetEventUseCase;
import com.flashticket.application.port.in.queue.CheckQueuePositionUseCase;
import com.flashticket.application.port.in.queue.EnterQueueUseCase;
import com.flashticket.application.port.in.queue.LeaveQueueUseCase;
import com.flashticket.application.port.in.queue.PromoteQueueUseCase;
import com.flashticket.application.port.out.queue.QueueRepositoryPort;
import com.flashticket.application.port.out.queue.QueueRepositoryPort.EnterResult;
import com.flashticket.application.port.out.queue.QueueRepositoryPort.QueueLookup;
import com.flashticket.domain.event.EventStatus;
import com.flashticket.domain.queue.QueueEntry;
import com.flashticket.domain.queue.QueuePosition;
import com.flashticket.domain.queue.QueueStatus;
import com.flashticket.global.exception.ApiException;
import com.flashticket.global.exception.ErrorCode;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** 대기열 유즈케이스 구현체. */
@Service
public class QueueService
    implements EnterQueueUseCase,
        CheckQueuePositionUseCase,
        LeaveQueueUseCase,
        PromoteQueueUseCase {

  private static final Logger log = LoggerFactory.getLogger(QueueService.class);

  private final QueueRepositoryPort queueRepositoryPort;
  private final GetEventUseCase getEventUseCase;
  private final int admissionCapacity;
  private final Duration eligibleTtl;
  private final int batchSize;
  private final long intervalMs;

  /**
   * @throws IllegalArgumentException 설정값이 0 이하인 경우. 통과가 영원히 멈추는 설정으로 기동되지 않게 한다.
   */
  public QueueService(
      QueueRepositoryPort queueRepositoryPort,
      GetEventUseCase getEventUseCase,
      @Value("${app.queue.admission-capacity:500}") int admissionCapacity,
      @Value("${app.queue.eligible-ttl-seconds:300}") long eligibleTtlSeconds,
      @Value("${app.queue.scheduler.batch-size:100}") int batchSize,
      @Value("${app.queue.scheduler.interval-ms:3000}") long intervalMs) {
    requirePositive("app.queue.admission-capacity", admissionCapacity);
    requirePositive("app.queue.eligible-ttl-seconds", eligibleTtlSeconds);
    requirePositive("app.queue.scheduler.batch-size", batchSize);
    requirePositive("app.queue.scheduler.interval-ms", intervalMs);
    this.queueRepositoryPort = queueRepositoryPort;
    this.getEventUseCase = getEventUseCase;
    this.admissionCapacity = admissionCapacity;
    this.eligibleTtl = Duration.ofSeconds(eligibleTtlSeconds);
    this.batchSize = batchSize;
    this.intervalMs = intervalMs;
  }

  /**
   * {@inheritDoc}
   *
   * <p>공개 상태가 아닌 이벤트면 {@link ErrorCode#EVENT_NOT_ON_SALE}, 이미 대기 중이거나 통과한 사용자면 {@link
   * ErrorCode#ALREADY_IN_QUEUE}를 던진다.
   *
   * <p>대기열 상태를 이벤트보다 먼저 읽는다. 이벤트 캐시는 장애 시 DB로 넘어가므로, 저장소 장애를 여기서 먼저 걸러야 몰린 요청이 DB로 가지 않는다. 중복 여부의
   * 최종 판정은 저장소의 진입 연산이 한다.
   *
   * @throws java.util.NoSuchElementException 이벤트가 존재하지 않을 때
   */
  @Override
  public QueueEntry enter(EnterQueueCommand command) {
    switch (queueRepositoryPort.find(command.eventId(), command.userId(), Instant.now())) {
      case QueueLookup.Waiting waiting -> throw alreadyWaiting(command);
      case QueueLookup.Admitted admitted -> throw alreadyAdmitted(command);
      case QueueLookup.Absent absent -> requireOnSale(command.eventId());
    }

    QueueEntry entry = QueueEntry.create(command.eventId(), command.userId());
    return switch (queueRepositoryPort.enter(entry)) {
      case EnterResult.Entered(long rank) -> entry.withRank(rank);
      case EnterResult.AlreadyWaiting() -> throw alreadyWaiting(command);
      case EnterResult.AlreadyAdmitted() -> throw alreadyAdmitted(command);
    };
  }

  /**
   * {@inheritDoc}
   *
   * <p>ELIGIBLE 상태이면 position null로 반환한다. 대기열에 없거나 통과 자격이 만료됐으면 {@link ErrorCode#NOT_IN_QUEUE}를
   * 던진다.
   */
  @Override
  public QueueStatusResult checkStatus(Long eventId, Long userId) {
    return switch (queueRepositoryPort.find(eventId, userId, Instant.now())) {
      case QueueLookup.Admitted() -> new QueueStatusResult(QueueStatus.ELIGIBLE, null);
      case QueueLookup.Waiting(long rank, long totalWaiting) ->
          new QueueStatusResult(
              QueueStatus.WAITING,
              QueuePosition.estimate(rank, totalWaiting, batchSize, intervalMs));
      case QueueLookup.Absent() ->
          throw new ApiException(
              ErrorCode.NOT_IN_QUEUE, "User " + userId + " is not in queue for event " + eventId);
    };
  }

  /** {@inheritDoc} */
  @Override
  public void leave(Long eventId, Long userId) {
    queueRepositoryPort.leave(eventId, userId);
  }

  /** {@inheritDoc} */
  @Override
  public int promote(Long eventId) {
    return queueRepositoryPort.admit(
        eventId, admissionCapacity, batchSize, Instant.now(), eligibleTtl);
  }

  /** {@inheritDoc} */
  @Override
  public void promoteAll() {
    for (Long eventId : queueRepositoryPort.getActiveQueueEventIds()) {
      try {
        int promoted = promote(eventId);
        if (promoted > 0) {
          log.info("Promoted {} users for event {}", promoted, eventId);
        }
      } catch (Exception e) {
        log.error("Queue promotion failed for event {}: {}", eventId, e.getMessage());
      }
    }
  }

  /** 상세 조회 캐시를 거치므로 진입 요청마다 DB를 조회하지 않는다. */
  private void requireOnSale(Long eventId) {
    EventStatus status = getEventUseCase.getEvent(eventId).getStatus();
    if (status != EventStatus.PUBLISHED) {
      throw new ApiException(
          ErrorCode.EVENT_NOT_ON_SALE, "Event " + eventId + " is not on sale: " + status);
    }
  }

  private static ApiException alreadyWaiting(EnterQueueCommand command) {
    return new ApiException(
        ErrorCode.ALREADY_IN_QUEUE,
        "User " + command.userId() + " is already waiting in queue for event " + command.eventId());
  }

  private static ApiException alreadyAdmitted(EnterQueueCommand command) {
    return new ApiException(
        ErrorCode.ALREADY_IN_QUEUE,
        "User " + command.userId() + " is already eligible for event " + command.eventId());
  }

  private static void requirePositive(String property, long value) {
    if (value <= 0) {
      throw new IllegalArgumentException(property + " must be positive: " + value);
    }
  }
}
