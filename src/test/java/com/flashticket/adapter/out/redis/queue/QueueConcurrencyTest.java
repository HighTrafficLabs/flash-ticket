package com.flashticket.adapter.out.redis.queue;

import static org.assertj.core.api.Assertions.assertThat;

import com.flashticket.adapter.in.scheduler.QueuePromotionScheduler;
import com.flashticket.application.port.in.queue.CheckQueuePositionUseCase;
import com.flashticket.application.port.in.queue.EnterQueueUseCase;
import com.flashticket.application.port.in.queue.EnterQueueUseCase.EnterQueueCommand;
import com.flashticket.application.port.out.event.EventRepositoryPort;
import com.flashticket.application.port.out.queue.QueueRepositoryPort;
import com.flashticket.application.port.out.queue.QueueRepositoryPort.QueueLookup;
import com.flashticket.domain.event.EventStatus;
import com.flashticket.domain.queue.QueueEntry;
import com.flashticket.domain.queue.QueueStatus;
import com.flashticket.global.exception.ApiException;
import com.flashticket.global.exception.ErrorCode;
import com.flashticket.support.EventFixture;
import com.flashticket.support.IntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongFunction;
import java.util.stream.LongStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;

/** 실제 Redis 위에서 대기열의 순서·정원·동시성 보장을 검증하는 통합 테스트. */
@IntegrationTest
class QueueConcurrencyTest {

  @Autowired private EnterQueueUseCase enterQueueUseCase;
  @Autowired private CheckQueuePositionUseCase checkQueuePositionUseCase;
  @Autowired private QueuePromotionScheduler queuePromotionScheduler;
  @Autowired private QueueRepositoryPort queueRepositoryPort;
  @Autowired private EventRepositoryPort eventRepositoryPort;
  @Autowired private StringRedisTemplate redisTemplate;

  @Value("${app.queue.admission-capacity}")
  private int admissionCapacity;

  private Long eventId;

  @BeforeEach
  void createEvent() {
    eventId = eventRepositoryPort.save(EventFixture.event(EventStatus.PUBLISHED)).getId();
  }

  @Test
  @DisplayName("스케줄러가 몇 번을 돌아도 동시에 통과 상태인 인원은 정원을 넘지 않는다")
  void scheduler_neverAdmitsMoreThanCapacity() {
    List<Long> userIds = LongStream.rangeClosed(1, admissionCapacity + 200L).boxed().toList();
    userIds.forEach(userId -> enterQueueUseCase.enter(new EnterQueueCommand(eventId, userId)));

    for (int tick = 0; tick < 10; tick++) {
      queuePromotionScheduler.promoteWaitingUsers();
    }

    long eligible =
        userIds.stream()
            .filter(
                userId ->
                    checkQueuePositionUseCase.checkStatus(eventId, userId).status()
                        == QueueStatus.ELIGIBLE)
            .count();
    assertThat(eligible).as("통과 상태 인원").isEqualTo(admissionCapacity);
  }

  @Test
  @DisplayName("같은 밀리초에 진입해도 먼저 온 사용자가 앞 순번을 받는다")
  void enter_sameMillisecond_keepsArrivalOrder() {
    long sameMillis = System.currentTimeMillis();
    List<Long> arrivalOrder = List.of(9L, 10L, 2L, 100L);
    arrivalOrder.forEach(
        userId ->
            queueRepositoryPort.enter(
                QueueEntry.reconstitute(eventId, userId, QueueStatus.WAITING, sameMillis, null)));

    List<Long> ranks =
        arrivalOrder.stream()
            .map(userId -> checkQueuePositionUseCase.checkStatus(eventId, userId).position().rank())
            .toList();

    assertThat(ranks).as("도착 순서 %s 의 순번", arrivalOrder).containsExactly(0L, 1L, 2L, 3L);
  }

  @Test
  @DisplayName("200명이 동시에 진입하면 0부터 199까지의 순번을 빠짐없이 하나씩 받는다")
  void enter_200Concurrent_getsDistinctConsecutiveRanks() throws Exception {
    List<Long> ranks =
        runConcurrently(
            200,
            userId ->
                enterQueueUseCase.enter(new EnterQueueCommand(eventId, userId + 1)).getRank());

    assertThat(ranks)
        .containsExactlyInAnyOrderElementsOf(LongStream.range(0, 200).boxed().toList());
  }

  @Test
  @DisplayName("같은 사용자가 동시에 50번 진입해도 정확히 한 번만 받아들인다")
  void enter_sameUserConcurrently_acceptedOnce() throws Exception {
    List<Boolean> accepted =
        runConcurrently(
            50,
            attempt -> {
              try {
                enterQueueUseCase.enter(new EnterQueueCommand(eventId, 1L));
                return true;
              } catch (ApiException e) {
                assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ALREADY_IN_QUEUE);
                return false;
              }
            });

    assertThat(accepted).filteredOn(Boolean::booleanValue).hasSize(1);
    assertThat(checkQueuePositionUseCase.checkStatus(eventId, 1L).position().totalWaiting())
        .isEqualTo(1);
  }

  @Test
  @DisplayName("여러 인스턴스가 진입과 동시에 통과 처리해도 정원을 넘지 않고 아무도 사라지지 않는다")
  void admit_concurrentCallers_keepCapacityAndLoseNobody() throws Exception {
    int capacity = 120;
    int batchSize = 50;
    int enteredBefore = 150;
    int enteringNow = 150;
    int admitCallers = 8;
    Instant now = Instant.now();
    for (long userId = 0; userId < enteredBefore; userId++) {
      queueRepositoryPort.enter(QueueEntry.create(eventId, userId));
    }

    List<Integer> admittedPerCall =
        runConcurrently(
            enteringNow + admitCallers,
            index -> {
              if (index < admitCallers) {
                return queueRepositoryPort.admit(
                    eventId, capacity, batchSize, now, Duration.ofMinutes(5));
              }
              queueRepositoryPort.enter(
                  QueueEntry.create(eventId, enteredBefore + index - admitCallers));
              return 0;
            });

    Set<String> waiting = members("waiting");
    Set<String> admitted = members("admitted");
    assertThat(admittedPerCall.stream().mapToInt(Integer::intValue).sum()).isEqualTo(capacity);
    assertThat(admitted).hasSize(capacity).doesNotContainAnyElementsOf(waiting);
    assertThat(Stream.concat(waiting.stream(), admitted.stream()))
        .containsExactlyInAnyOrderElementsOf(
            LongStream.range(0, enteredBefore + enteringNow).mapToObj(Long::toString).toList());
  }

  @Test
  @DisplayName("통과 처리되는 순간에 상태를 조회해도 대기열에 없다고 응답하지 않는다")
  void find_whileBeingAdmitted_neverReturnsAbsent() throws Exception {
    int users = 500;
    int readers = 4;
    Instant now = Instant.now();
    for (long userId = 0; userId < users; userId++) {
      queueRepositoryPort.enter(QueueEntry.create(eventId, userId));
    }
    AtomicLong front = new AtomicLong();

    List<Long> absentCounts =
        runConcurrently(
            readers + 1,
            index -> {
              long absent = 0;
              if (index == 0) {
                for (long userId = 0; userId < users; userId++) {
                  front.set(userId);
                  queueRepositoryPort.admit(eventId, users, 1, now, Duration.ofMinutes(5));
                }
                front.set(users);
                return absent;
              }
              for (long userId = front.get(); userId < users; userId = front.get()) {
                if (queueRepositoryPort.find(eventId, userId, now) instanceof QueueLookup.Absent) {
                  absent++;
                }
              }
              return absent;
            });

    assertThat(absentCounts).containsOnly(0L);
    assertThat(members("admitted")).hasSize(users);
  }

  private Set<String> members(String keyName) {
    return redisTemplate.opsForZSet().range("queue:{" + eventId + "}:" + keyName, 0, -1);
  }

  /** {@code count}개 스레드를 한꺼번에 출발시키고 모든 결과를 모은다. 인자는 0부터 시작하는 스레드 번호다. */
  private static <T> List<T> runConcurrently(int count, LongFunction<T> task) throws Exception {
    CountDownLatch start = new CountDownLatch(1);
    try (ExecutorService executor = Executors.newFixedThreadPool(count)) {
      List<Future<T>> futures =
          LongStream.range(0, count)
              .mapToObj(
                  index ->
                      executor.submit(
                          () -> {
                            start.await();
                            return task.apply(index);
                          }))
              .toList();
      start.countDown();
      List<T> results = new ArrayList<>(count);
      for (Future<T> future : futures) {
        results.add(future.get(30, TimeUnit.SECONDS));
      }
      return results;
    }
  }
}
