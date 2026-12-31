package com.flashticket.application.service.queue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;

import com.flashticket.application.port.in.event.GetEventUseCase;
import com.flashticket.application.port.in.queue.CheckQueuePositionUseCase.QueueStatusResult;
import com.flashticket.application.port.in.queue.EnterQueueUseCase.EnterQueueCommand;
import com.flashticket.application.port.out.queue.QueueRepositoryPort;
import com.flashticket.application.port.out.queue.QueueRepositoryPort.EnterResult;
import com.flashticket.application.port.out.queue.QueueRepositoryPort.QueueLookup;
import com.flashticket.domain.event.EventStatus;
import com.flashticket.domain.queue.QueueEntry;
import com.flashticket.domain.queue.QueuePosition;
import com.flashticket.domain.queue.QueueStatus;
import com.flashticket.global.exception.ApiException;
import com.flashticket.global.exception.ErrorCode;
import com.flashticket.support.EventFixture;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.NoSuchElementException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * {@link QueueService} 유즈케이스 구현 테스트.
 *
 * <p>QueueRepositoryPort와 이벤트 조회를 목으로 두고 진입 규칙, 결과 변환, 설정 검증을 확인한다.
 */
class QueueServiceTest {

  private static final long EVENT_ID = 10L;
  private static final long USER_ID = 1L;
  private static final int CAPACITY = 50;
  private static final int BATCH_SIZE = 10;

  @Mock private QueueRepositoryPort queueRepositoryPort;

  @Mock private GetEventUseCase getEventUseCase;

  private QueueService queueService;

  @BeforeEach
  void setUp() {
    MockitoAnnotations.openMocks(this);
    queueService =
        new QueueService(queueRepositoryPort, getEventUseCase, CAPACITY, 300L, BATCH_SIZE, 3000L);
    givenLookup(new QueueLookup.Absent());
  }

  @Test
  @DisplayName("enter는 공개된 이벤트에 진입시키고 저장소가 돌려준 순번을 담아 반환한다")
  void enter_whenPublished_returnsEntryWithRank() {
    givenEvent(EventStatus.PUBLISHED);
    given(queueRepositoryPort.enter(any(QueueEntry.class))).willReturn(new EnterResult.Entered(7));

    QueueEntry entry = queueService.enter(new EnterQueueCommand(EVENT_ID, USER_ID));

    assertThat(entry.getEventId()).isEqualTo(EVENT_ID);
    assertThat(entry.getUserId()).isEqualTo(USER_ID);
    assertThat(entry.getStatus()).isEqualTo(QueueStatus.WAITING);
    assertThat(entry.getRank()).isEqualTo(7);
  }

  @Test
  @DisplayName("enter 시 이벤트가 없으면 NoSuchElementException을 전파하고 대기열을 건드리지 않는다")
  void enter_whenEventMissing_doesNotTouchQueue() {
    given(getEventUseCase.getEvent(EVENT_ID)).willThrow(new NoSuchElementException("missing"));

    assertThatThrownBy(() -> queueService.enter(new EnterQueueCommand(EVENT_ID, USER_ID)))
        .isInstanceOf(NoSuchElementException.class);
    then(queueRepositoryPort).should(never()).enter(any());
  }

  @ParameterizedTest
  @EnumSource(value = EventStatus.class, names = "PUBLISHED", mode = EnumSource.Mode.EXCLUDE)
  @DisplayName("enter 시 이벤트가 공개 상태가 아니면 EVENT_NOT_ON_SALE을 던지고 대기열을 건드리지 않는다")
  void enter_whenNotPublished_throwsNotOnSale(EventStatus status) {
    givenEvent(status);

    assertApiException(
        () -> queueService.enter(new EnterQueueCommand(EVENT_ID, USER_ID)),
        ErrorCode.EVENT_NOT_ON_SALE);
    then(queueRepositoryPort).should(never()).enter(any());
  }

  @Test
  @DisplayName("enter 시 대기열 저장소가 장애면 이벤트를 조회하지 않고 바로 QUEUE_UNAVAILABLE을 던진다")
  void enter_whenQueueUnavailable_doesNotLookUpEvent() {
    given(queueRepositoryPort.find(eq(EVENT_ID), eq(USER_ID), any()))
        .willThrow(new ApiException(ErrorCode.QUEUE_UNAVAILABLE, "down"));

    assertApiException(
        () -> queueService.enter(new EnterQueueCommand(EVENT_ID, USER_ID)),
        ErrorCode.QUEUE_UNAVAILABLE);
    then(getEventUseCase).shouldHaveNoInteractions();
  }

  @Test
  @DisplayName("enter 시 이미 대기 중이거나 통과한 것으로 조회되면 이벤트를 조회하지 않고 ALREADY_IN_QUEUE를 던진다")
  void enter_whenAlreadyInQueue_doesNotLookUpEvent() {
    for (QueueLookup lookup : List.of(new QueueLookup.Waiting(0, 1), new QueueLookup.Admitted())) {
      givenLookup(lookup);

      assertApiException(
          () -> queueService.enter(new EnterQueueCommand(EVENT_ID, USER_ID)),
          ErrorCode.ALREADY_IN_QUEUE);
    }
    then(getEventUseCase).shouldHaveNoInteractions();
    then(queueRepositoryPort).should(never()).enter(any());
  }

  @Test
  @DisplayName("enter 시 조회 직후 다른 요청이 먼저 진입해 스크립트가 중복을 알리면 ALREADY_IN_QUEUE를 던진다")
  void enter_whenDuplicate_throwsAlreadyInQueue() {
    givenEvent(EventStatus.PUBLISHED);
    given(queueRepositoryPort.enter(any(QueueEntry.class)))
        .willReturn(new EnterResult.AlreadyWaiting(), new EnterResult.AlreadyAdmitted());

    for (int attempt = 0; attempt < 2; attempt++) {
      assertApiException(
          () -> queueService.enter(new EnterQueueCommand(EVENT_ID, USER_ID)),
          ErrorCode.ALREADY_IN_QUEUE);
    }
  }

  @Test
  @DisplayName("checkStatus는 대기자의 순번과 통과 처리 속도로 계산한 예상 시간을 반환한다")
  void checkStatus_whenWaiting_returnsPositionWithEstimate() {
    given(queueRepositoryPort.find(eq(EVENT_ID), eq(USER_ID), any()))
        .willReturn(new QueueLookup.Waiting(25, 40));

    QueueStatusResult result = queueService.checkStatus(EVENT_ID, USER_ID);

    assertThat(result.status()).isEqualTo(QueueStatus.WAITING);
    assertThat(result.position()).isEqualTo(new QueuePosition(25, 40, 9));
  }

  @Test
  @DisplayName("checkStatus는 통과한 사용자에게 순번 없이 ELIGIBLE을 반환한다")
  void checkStatus_whenAdmitted_returnsEligible() {
    given(queueRepositoryPort.find(eq(EVENT_ID), eq(USER_ID), any()))
        .willReturn(new QueueLookup.Admitted());

    assertThat(queueService.checkStatus(EVENT_ID, USER_ID))
        .isEqualTo(new QueueStatusResult(QueueStatus.ELIGIBLE, null));
  }

  @Test
  @DisplayName("checkStatus 시 대기열에 없으면 NOT_IN_QUEUE를 던진다")
  void checkStatus_whenAbsent_throwsNotInQueue() {
    given(queueRepositoryPort.find(eq(EVENT_ID), eq(USER_ID), any()))
        .willReturn(new QueueLookup.Absent());

    assertApiException(() -> queueService.checkStatus(EVENT_ID, USER_ID), ErrorCode.NOT_IN_QUEUE);
  }

  @Test
  @DisplayName("leave는 저장소에 위임한다")
  void leave_delegatesToRepository() {
    queueService.leave(EVENT_ID, USER_ID);

    then(queueRepositoryPort).should().leave(EVENT_ID, USER_ID);
  }

  @Test
  @DisplayName("promote는 설정된 정원·배치 크기·유지 시간으로 통과 처리한다")
  void promote_usesConfiguredLimits() {
    given(
            queueRepositoryPort.admit(
                eq(EVENT_ID), eq(CAPACITY), eq(BATCH_SIZE), any(), eq(Duration.ofSeconds(300))))
        .willReturn(4);

    assertThat(queueService.promote(EVENT_ID)).isEqualTo(4);
  }

  @Test
  @DisplayName("promoteAll은 한 이벤트가 실패해도 나머지 이벤트를 계속 처리한다")
  void promoteAll_whenOneEventFails_continuesWithOthers() {
    given(queueRepositoryPort.getActiveQueueEventIds())
        .willReturn(new LinkedHashSet<>(List.of(1L, 2L, 3L)));
    given(queueRepositoryPort.admit(eq(2L), anyInt(), anyInt(), any(), any()))
        .willThrow(new ApiException(ErrorCode.QUEUE_UNAVAILABLE, "down"));

    queueService.promoteAll();

    then(queueRepositoryPort).should().admit(eq(1L), anyInt(), anyInt(), any(), any());
    then(queueRepositoryPort).should().admit(eq(3L), anyInt(), anyInt(), any(), any());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "app.queue.admission-capacity",
        "app.queue.eligible-ttl-seconds",
        "app.queue.scheduler.batch-size",
        "app.queue.scheduler.interval-ms",
      })
  @DisplayName("설정값이 0 이하이면 애플리케이션이 기동되지 않는다")
  void startup_whenSettingNotPositive_fails(String property) {
    ApplicationContextRunner runner =
        new ApplicationContextRunner()
            .withBean(QueueRepositoryPort.class, () -> mock(QueueRepositoryPort.class))
            .withBean(GetEventUseCase.class, () -> mock(GetEventUseCase.class))
            .withUserConfiguration(QueueService.class);

    runner.withPropertyValues(property + "=1").run(ctx -> assertThat(ctx).hasNotFailed());
    for (String invalid : List.of("0", "-1")) {
      runner
          .withPropertyValues(property + "=" + invalid)
          .run(
              ctx ->
                  assertThat(ctx)
                      .getFailure()
                      .rootCause()
                      .isInstanceOf(IllegalArgumentException.class)
                      .hasMessageContaining(property));
    }
  }

  private void givenLookup(QueueLookup lookup) {
    given(queueRepositoryPort.find(eq(EVENT_ID), eq(USER_ID), any())).willReturn(lookup);
  }

  private void givenEvent(EventStatus status) {
    given(getEventUseCase.getEvent(EVENT_ID))
        .willReturn(EventFixture.event(status).withId(EVENT_ID));
  }

  private static void assertApiException(ThrowingCallable call, ErrorCode expected) {
    assertThatThrownBy(call)
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).getErrorCode())
        .isEqualTo(expected);
  }
}
