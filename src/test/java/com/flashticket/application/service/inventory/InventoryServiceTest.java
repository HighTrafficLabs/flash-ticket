package com.flashticket.application.service.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

import com.flashticket.application.port.in.inventory.CreateInventoryUseCase.CreateInventoryCommand;
import com.flashticket.application.port.in.inventory.DeductStockUseCase.DeductStockCommand;
import com.flashticket.application.port.in.inventory.RestoreStockUseCase.RestoreStockCommand;
import com.flashticket.application.port.out.event.EventRepositoryPort;
import com.flashticket.application.port.out.inventory.InventoryRepositoryPort;
import com.flashticket.domain.event.EventStatus;
import com.flashticket.domain.inventory.Inventory;
import com.flashticket.domain.inventory.Stock;
import com.flashticket.global.exception.ApiException;
import com.flashticket.global.exception.ErrorCode;
import com.flashticket.support.EventFixture;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

/**
 * {@link InventoryService} 유즈케이스 구현 테스트.
 *
 * <p>InventoryRepositoryPort를 목으로 두고 도메인 로직 위임과 예외 처리를 검증한다.
 */
class InventoryServiceTest {

  @Mock private InventoryRepositoryPort inventoryRepositoryPort;

  @Mock private EventRepositoryPort eventRepositoryPort;

  private InventoryService inventoryService;

  @BeforeEach
  void setUp() {
    MockitoAnnotations.openMocks(this);
    inventoryService = new InventoryService(inventoryRepositoryPort, eventRepositoryPort);
    given(eventRepositoryPort.findById(1L))
        .willReturn(Optional.of(EventFixture.event(EventStatus.PUBLISHED).withId(1L)));
  }

  @Test
  @DisplayName("CreateInventoryCommand로 재고를 생성하면 리포지토리에 저장된다")
  void createInventory_savesViaRepository() {
    CreateInventoryCommand command = new CreateInventoryCommand(1L, "VIP", 500);
    Inventory saved = Inventory.reconstitute(10L, 1L, "VIP", new Stock(500, 500));

    given(inventoryRepositoryPort.findByEventIdAndSeatCategory(1L, "VIP"))
        .willReturn(Optional.empty());
    given(inventoryRepositoryPort.save(any(Inventory.class))).willReturn(saved);

    Inventory result = inventoryService.createInventory(command);

    then(inventoryRepositoryPort).should().save(any(Inventory.class));
    assertThat(result.getEventId()).isEqualTo(1L);
    assertThat(result.getSeatCategory()).isEqualTo("VIP");
    assertThat(result.getStock().totalQuantity()).isEqualTo(500);
  }

  @Test
  @DisplayName("존재하지 않는 이벤트에 재고를 생성하면 NOT_FOUND ApiException을 던지고 저장하지 않는다")
  void createInventory_whenEventMissing_throwsApiException() {
    CreateInventoryCommand command = new CreateInventoryCommand(99L, "VIP", 500);
    given(eventRepositoryPort.findById(99L)).willReturn(Optional.empty());

    assertThatThrownBy(() -> inventoryService.createInventory(command))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).getErrorCode())
        .isEqualTo(ErrorCode.NOT_FOUND);
    then(inventoryRepositoryPort).shouldHaveNoInteractions();
  }

  @Test
  @DisplayName("이미 존재하는 재고를 생성하면 DUPLICATE_INVENTORY ApiException을 던진다")
  void createInventory_whenDuplicate_throwsApiException() {
    CreateInventoryCommand command = new CreateInventoryCommand(1L, "VIP", 500);
    Inventory existing = Inventory.reconstitute(10L, 1L, "VIP", new Stock(500, 500));

    given(inventoryRepositoryPort.findByEventIdAndSeatCategory(1L, "VIP"))
        .willReturn(Optional.of(existing));

    assertThatThrownBy(() -> inventoryService.createInventory(command))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).getErrorCode())
        .isEqualTo(ErrorCode.DUPLICATE_INVENTORY);
  }

  @Test
  @DisplayName("deductStock은 비관적 락으로 조회 후 차감하여 저장한다")
  void deductStock_findsWithForUpdate_deductsAndSaves() {
    DeductStockCommand command = new DeductStockCommand(1L, "VIP", 3);
    Inventory inventory = Inventory.reconstitute(10L, 1L, "VIP", new Stock(100, 10));
    Inventory deducted = Inventory.reconstitute(10L, 1L, "VIP", new Stock(100, 7));

    given(inventoryRepositoryPort.findByEventIdAndSeatCategoryForUpdate(1L, "VIP"))
        .willReturn(Optional.of(inventory));
    given(inventoryRepositoryPort.save(any(Inventory.class))).willReturn(deducted);

    Inventory result = inventoryService.deductStock(command);

    then(inventoryRepositoryPort).should().findByEventIdAndSeatCategoryForUpdate(1L, "VIP");
    then(inventoryRepositoryPort).should().save(any(Inventory.class));
    assertThat(result.getStock().remainingQuantity()).isEqualTo(7);
  }

  @Test
  @DisplayName("deductStock 시 재고가 없으면 NOT_FOUND ApiException을 던진다")
  void deductStock_whenNotFound_throwsApiException() {
    DeductStockCommand command = new DeductStockCommand(1L, "VIP", 3);

    given(inventoryRepositoryPort.findByEventIdAndSeatCategoryForUpdate(1L, "VIP"))
        .willReturn(Optional.empty());

    assertThatThrownBy(() -> inventoryService.deductStock(command))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).getErrorCode())
        .isEqualTo(ErrorCode.NOT_FOUND);
  }

  @Test
  @DisplayName("deductStock 시 잔여량이 부족하면 INSUFFICIENT_STOCK ApiException을 던진다")
  void deductStock_whenInsufficientStock_throwsApiException() {
    DeductStockCommand command = new DeductStockCommand(1L, "VIP", 50);
    Inventory inventory = Inventory.reconstitute(10L, 1L, "VIP", new Stock(100, 10));

    given(inventoryRepositoryPort.findByEventIdAndSeatCategoryForUpdate(1L, "VIP"))
        .willReturn(Optional.of(inventory));

    assertThatThrownBy(() -> inventoryService.deductStock(command))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).getErrorCode())
        .isEqualTo(ErrorCode.INSUFFICIENT_STOCK);
  }

  @Test
  @DisplayName("restoreStock은 비관적 락으로 조회 후 복원하여 저장한다")
  void restoreStock_findsWithForUpdate_restoresAndSaves() {
    RestoreStockCommand command = new RestoreStockCommand(1L, "VIP", 3);
    Inventory inventory = Inventory.reconstitute(10L, 1L, "VIP", new Stock(100, 7));
    Inventory restored = Inventory.reconstitute(10L, 1L, "VIP", new Stock(100, 10));

    given(inventoryRepositoryPort.findByEventIdAndSeatCategoryForUpdate(1L, "VIP"))
        .willReturn(Optional.of(inventory));
    given(inventoryRepositoryPort.save(any(Inventory.class))).willReturn(restored);

    Inventory result = inventoryService.restoreStock(command);

    then(inventoryRepositoryPort).should().findByEventIdAndSeatCategoryForUpdate(1L, "VIP");
    then(inventoryRepositoryPort).should().save(any(Inventory.class));
    assertThat(result.getStock().remainingQuantity()).isEqualTo(10);
  }

  @Test
  @DisplayName("restoreStock 시 재고가 없으면 NOT_FOUND ApiException을 던진다")
  void restoreStock_whenNotFound_throwsApiException() {
    RestoreStockCommand command = new RestoreStockCommand(1L, "VIP", 3);

    given(inventoryRepositoryPort.findByEventIdAndSeatCategoryForUpdate(1L, "VIP"))
        .willReturn(Optional.empty());

    assertThatThrownBy(() -> inventoryService.restoreStock(command))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).getErrorCode())
        .isEqualTo(ErrorCode.NOT_FOUND);
  }

  @Test
  @DisplayName("restoreStock 시 복원 후 총량을 초과하면 도메인 IllegalStateException이 전파된다")
  void restoreStock_whenExceedsTotal_propagatesIllegalStateException() {
    RestoreStockCommand command = new RestoreStockCommand(1L, "VIP", 50);
    Inventory inventory = Inventory.reconstitute(10L, 1L, "VIP", new Stock(100, 90));

    given(inventoryRepositoryPort.findByEventIdAndSeatCategoryForUpdate(1L, "VIP"))
        .willReturn(Optional.of(inventory));

    assertThatThrownBy(() -> inventoryService.restoreStock(command))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("exceeds total");
  }

  @Test
  @DisplayName("getInventory는 이벤트 ID와 좌석 등급으로 조회한다")
  void getInventory_findsByEventIdAndSeatCategory() {
    Inventory inventory = Inventory.reconstitute(10L, 1L, "VIP", new Stock(100, 80));

    given(inventoryRepositoryPort.findByEventIdAndSeatCategory(1L, "VIP"))
        .willReturn(Optional.of(inventory));

    Inventory result = inventoryService.getInventory(1L, "VIP");

    assertThat(result).isSameAs(inventory);
    then(inventoryRepositoryPort).should().findByEventIdAndSeatCategory(1L, "VIP");
  }

  @Test
  @DisplayName("getInventory 시 재고가 없으면 NOT_FOUND ApiException을 던진다")
  void getInventory_whenNotFound_throwsApiException() {
    given(inventoryRepositoryPort.findByEventIdAndSeatCategory(99L, "VIP"))
        .willReturn(Optional.empty());

    assertThatThrownBy(() -> inventoryService.getInventory(99L, "VIP"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).getErrorCode())
        .isEqualTo(ErrorCode.NOT_FOUND);
  }
}
