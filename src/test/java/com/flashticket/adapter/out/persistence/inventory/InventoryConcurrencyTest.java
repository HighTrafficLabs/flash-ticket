package com.flashticket.adapter.out.persistence.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import com.flashticket.application.port.in.inventory.CreateInventoryUseCase;
import com.flashticket.application.port.in.inventory.CreateInventoryUseCase.CreateInventoryCommand;
import com.flashticket.application.port.in.inventory.DeductStockUseCase;
import com.flashticket.application.port.in.inventory.DeductStockUseCase.DeductStockCommand;
import com.flashticket.application.port.in.inventory.GetInventoryUseCase;
import com.flashticket.application.port.out.event.EventRepositoryPort;
import com.flashticket.domain.event.EventStatus;
import com.flashticket.domain.inventory.Inventory;
import com.flashticket.global.exception.ApiException;
import com.flashticket.global.exception.ErrorCode;
import com.flashticket.support.EventFixture;
import com.flashticket.support.IntegrationTest;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 재고 동시성 통합 테스트.
 *
 * <p>비관적 락이 적용된 {@code deductStock}이 멀티스레드 경합 상황에서도 초과 차감(overselling)을 방지하는지 검증한다.
 */
@IntegrationTest
class InventoryConcurrencyTest {

  @Autowired private CreateInventoryUseCase createInventoryUseCase;
  @Autowired private DeductStockUseCase deductStockUseCase;
  @Autowired private GetInventoryUseCase getInventoryUseCase;
  @Autowired private EventRepositoryPort eventRepositoryPort;

  @Test
  @DisplayName("100명이 동시에 1장씩 차감 — 100장 재고에서 정확히 0장 남아야 한다")
  void deductStock_100Concurrent_exactlyZeroRemaining() throws InterruptedException {
    // Given
    int totalStock = 100;
    int threadCount = 100;
    long eventId = createEvent();
    String seatCategory = "VIP";

    createInventoryUseCase.createInventory(
        new CreateInventoryCommand(eventId, seatCategory, totalStock));

    ExecutorService executor = Executors.newFixedThreadPool(threadCount);
    CountDownLatch startLatch = new CountDownLatch(1);
    CountDownLatch doneLatch = new CountDownLatch(threadCount);
    AtomicInteger successCount = new AtomicInteger(0);
    AtomicInteger failureCount = new AtomicInteger(0);

    // When
    for (int i = 0; i < threadCount; i++) {
      executor.submit(
          () -> {
            try {
              startLatch.await();
              deductStockUseCase.deductStock(new DeductStockCommand(eventId, seatCategory, 1));
              successCount.incrementAndGet();
            } catch (ApiException e) {
              if (e.getErrorCode() == ErrorCode.INSUFFICIENT_STOCK) {
                failureCount.incrementAndGet();
              }
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
            } finally {
              doneLatch.countDown();
            }
          });
    }

    startLatch.countDown();
    doneLatch.await();
    executor.shutdown();

    // Then
    Inventory inventory = getInventoryUseCase.getInventory(eventId, seatCategory);
    assertThat(inventory.getStock().remainingQuantity()).isEqualTo(0);
    assertThat(successCount.get()).isEqualTo(100);
    assertThat(failureCount.get()).isEqualTo(0);
  }

  @Test
  @DisplayName("200명이 동시에 1장씩 차감 — 100장 재고에서 정확히 100명만 성공해야 한다")
  void deductStock_200Concurrent_only100Succeed() throws InterruptedException {
    // Given
    int totalStock = 100;
    int threadCount = 200;
    long eventId = createEvent();
    String seatCategory = "STANDARD";

    createInventoryUseCase.createInventory(
        new CreateInventoryCommand(eventId, seatCategory, totalStock));

    ExecutorService executor = Executors.newFixedThreadPool(threadCount);
    CountDownLatch startLatch = new CountDownLatch(1);
    CountDownLatch doneLatch = new CountDownLatch(threadCount);
    AtomicInteger successCount = new AtomicInteger(0);
    AtomicInteger failureCount = new AtomicInteger(0);

    // When
    for (int i = 0; i < threadCount; i++) {
      executor.submit(
          () -> {
            try {
              startLatch.await();
              deductStockUseCase.deductStock(new DeductStockCommand(eventId, seatCategory, 1));
              successCount.incrementAndGet();
            } catch (ApiException e) {
              if (e.getErrorCode() == ErrorCode.INSUFFICIENT_STOCK) {
                failureCount.incrementAndGet();
              }
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
            } finally {
              doneLatch.countDown();
            }
          });
    }

    startLatch.countDown();
    doneLatch.await();
    executor.shutdown();

    // Then
    Inventory inventory = getInventoryUseCase.getInventory(eventId, seatCategory);
    assertThat(inventory.getStock().remainingQuantity()).isEqualTo(0);
    assertThat(successCount.get()).isEqualTo(100);
    assertThat(failureCount.get()).isEqualTo(100);
  }

  @Test
  @DisplayName("동시 차감 후 재고가 음수가 되지 않는다")
  void deductStock_concurrent_remainingNeverNegative() throws InterruptedException {
    // Given
    int totalStock = 10;
    int threadCount = 50;
    long eventId = createEvent();
    String seatCategory = "ECONOMY";

    createInventoryUseCase.createInventory(
        new CreateInventoryCommand(eventId, seatCategory, totalStock));

    ExecutorService executor = Executors.newFixedThreadPool(threadCount);
    CountDownLatch startLatch = new CountDownLatch(1);
    CountDownLatch doneLatch = new CountDownLatch(threadCount);
    AtomicInteger successCount = new AtomicInteger(0);

    // When
    for (int i = 0; i < threadCount; i++) {
      executor.submit(
          () -> {
            try {
              startLatch.await();
              deductStockUseCase.deductStock(new DeductStockCommand(eventId, seatCategory, 1));
              successCount.incrementAndGet();
            } catch (ApiException e) {
              // INSUFFICIENT_STOCK 은 정상적인 실패 — 카운트만 무시
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
            } finally {
              doneLatch.countDown();
            }
          });
    }

    startLatch.countDown();
    doneLatch.await();
    executor.shutdown();

    // Then
    Inventory inventory = getInventoryUseCase.getInventory(eventId, seatCategory);
    assertThat(inventory.getStock().remainingQuantity()).isGreaterThanOrEqualTo(0);
    assertThat(successCount.get()).isLessThanOrEqualTo(totalStock);
  }

  private long createEvent() {
    return eventRepositoryPort.save(EventFixture.event(EventStatus.PUBLISHED)).getId();
  }
}
