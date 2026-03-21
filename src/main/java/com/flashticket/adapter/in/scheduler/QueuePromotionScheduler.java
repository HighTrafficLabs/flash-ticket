package com.flashticket.adapter.in.scheduler;

import com.flashticket.application.port.in.queue.PromoteQueueUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 대기열 통과 제어 스케줄러.
 *
 * <p>주기적으로 활성 이벤트의 대기열에서 상위 N명을 꺼내 ELIGIBLE 상태로 전이한다.
 *
 * <p><b>주의 — 단일 인스턴스 제약:</b> 분산 환경에서는 ShedLock 등으로 이 스케줄러가 단일 인스턴스에서만 실행되도록 보장해야 한다.
 * 여러 인스턴스가 동시에 실행되면 동일한 사용자가 중복으로 ELIGIBLE 처리될 수 있다.
 */
@Component
public class QueuePromotionScheduler {

  private static final Logger log = LoggerFactory.getLogger(QueuePromotionScheduler.class);

  private final PromoteQueueUseCase promoteQueueUseCase;
  private final int batchSize;

  public QueuePromotionScheduler(
      PromoteQueueUseCase promoteQueueUseCase,
      @Value("${app.queue.scheduler.batch-size:100}") int batchSize) {
    this.promoteQueueUseCase = promoteQueueUseCase;
    this.batchSize = batchSize;
  }

  @Scheduled(fixedDelayString = "${app.queue.scheduler.interval-ms:3000}")
  public void promoteWaitingUsers() {
    log.debug("Queue promotion tick — batch-size={}", batchSize);
    promoteQueueUseCase.promoteAll(batchSize);
  }
}
