package com.flashticket.adapter.in.scheduler;

import com.flashticket.application.port.in.queue.PromoteQueueUseCase;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 대기열 통과 제어 스케줄러.
 *
 * <p>주기적으로 활성 이벤트마다 남은 정원만큼 앞사람부터 ELIGIBLE 상태로 전이한다.
 *
 * <p>통과 처리는 저장소에서 원자적으로 이뤄지므로 여러 인스턴스가 동시에 실행해도 된다. 이때 정원은 전체 인스턴스를 합쳐 지켜지고, 정원에 여유가 있는 동안의 통과 속도는
 * 인스턴스 수만큼 빨라진다.
 */
@Component
public class QueuePromotionScheduler {

  private final PromoteQueueUseCase promoteQueueUseCase;

  public QueuePromotionScheduler(PromoteQueueUseCase promoteQueueUseCase) {
    this.promoteQueueUseCase = promoteQueueUseCase;
  }

  @Scheduled(fixedDelayString = "${app.queue.scheduler.interval-ms:3000}")
  public void promoteWaitingUsers() {
    promoteQueueUseCase.promoteAll();
  }
}
