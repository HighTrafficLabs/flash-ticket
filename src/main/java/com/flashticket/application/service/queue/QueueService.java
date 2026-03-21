package com.flashticket.application.service.queue;

import com.flashticket.application.port.in.queue.CheckQueuePositionUseCase;
import com.flashticket.application.port.in.queue.EnterQueueUseCase;
import com.flashticket.application.port.in.queue.LeaveQueueUseCase;
import com.flashticket.application.port.in.queue.PromoteQueueUseCase;
import com.flashticket.application.port.out.queue.QueueRepositoryPort;
import com.flashticket.domain.queue.QueueEntry;
import com.flashticket.domain.queue.QueuePosition;
import com.flashticket.domain.queue.QueueStatus;
import com.flashticket.global.exception.ApiException;
import com.flashticket.global.exception.ErrorCode;
import java.util.List;
import java.util.Set;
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
  private final long eligibleTtlSeconds;

  public QueueService(
      QueueRepositoryPort queueRepositoryPort,
      @Value("${app.queue.eligible-ttl-seconds:300}") long eligibleTtlSeconds) {
    this.queueRepositoryPort = queueRepositoryPort;
    this.eligibleTtlSeconds = eligibleTtlSeconds;
  }

  /**
   * {@inheritDoc}
   *
   * <p>이미 ELIGIBLE 상태이거나 대기열에 있으면 {@link ErrorCode#ALREADY_IN_QUEUE}를 던진다.
   */
  @Override
  public QueueEntry enter(EnterQueueCommand command) {
    if (queueRepositoryPort.isEligible(command.eventId(), command.userId())) {
      throw new ApiException(
          ErrorCode.ALREADY_IN_QUEUE,
          "User " + command.userId() + " is already eligible for event " + command.eventId());
    }
    if (queueRepositoryPort.isInQueue(command.eventId(), command.userId())) {
      throw new ApiException(
          ErrorCode.ALREADY_IN_QUEUE,
          "User "
              + command.userId()
              + " is already waiting in queue for event "
              + command.eventId());
    }

    QueueEntry entry = QueueEntry.create(command.eventId(), command.userId());
    boolean entered = queueRepositoryPort.enter(entry);
    if (!entered) {
      throw new ApiException(
          ErrorCode.ALREADY_IN_QUEUE,
          "User " + command.userId() + " failed to enter queue for event " + command.eventId());
    }

    return queueRepositoryPort
        .getPosition(command.eventId(), command.userId())
        .map(pos -> entry.withRank(pos.rank()))
        .orElse(entry);
  }

  /**
   * {@inheritDoc}
   *
   * <p>ELIGIBLE 상태이면 position null로 반환한다. 대기열에 없으면 {@link ErrorCode#NOT_IN_QUEUE}를 던진다.
   */
  @Override
  public QueueStatusResult checkStatus(Long eventId, Long userId) {
    if (queueRepositoryPort.isEligible(eventId, userId)) {
      return new QueueStatusResult(QueueStatus.ELIGIBLE, null);
    }

    QueuePosition position =
        queueRepositoryPort
            .getPosition(eventId, userId)
            .orElseThrow(
                () ->
                    new ApiException(
                        ErrorCode.NOT_IN_QUEUE,
                        "User " + userId + " is not in queue for event " + eventId));
    return new QueueStatusResult(QueueStatus.WAITING, position);
  }

  /** {@inheritDoc} */
  @Override
  public void leave(Long eventId, Long userId) {
    queueRepositoryPort.leave(eventId, userId);
  }

  /** {@inheritDoc} */
  @Override
  public int promote(Long eventId, int count) {
    List<QueueEntry> promoted = queueRepositoryPort.pollTopN(eventId, count);
    for (QueueEntry entry : promoted) {
      queueRepositoryPort.markEligible(entry.getEventId(), entry.getUserId(), eligibleTtlSeconds);
    }
    return promoted.size();
  }

  /** {@inheritDoc} */
  @Override
  public void promoteAll(int count) {
    Set<Long> activeEventIds = queueRepositoryPort.getActiveQueueEventIds();
    for (Long eventId : activeEventIds) {
      try {
        int promoted = promote(eventId, count);
        if (promoted > 0) {
          log.info("Promoted {} users for event {}", promoted, eventId);
        }
      } catch (Exception e) {
        log.error("Queue promotion failed for event {}: {}", eventId, e.getMessage());
      }
    }
  }
}
