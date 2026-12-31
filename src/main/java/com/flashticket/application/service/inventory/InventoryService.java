package com.flashticket.application.service.inventory;

import com.flashticket.application.port.in.inventory.CreateInventoryUseCase;
import com.flashticket.application.port.in.inventory.DeductStockUseCase;
import com.flashticket.application.port.in.inventory.GetInventoryUseCase;
import com.flashticket.application.port.in.inventory.RestoreStockUseCase;
import com.flashticket.application.port.out.event.EventRepositoryPort;
import com.flashticket.application.port.out.inventory.InventoryRepositoryPort;
import com.flashticket.domain.inventory.Inventory;
import com.flashticket.global.exception.ApiException;
import com.flashticket.global.exception.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 재고 유즈케이스 구현체.
 *
 * <p>동시성 안전이 필요한 차감·복원 메서드에는 비관적 락({@code ForUpdate}) 쿼리를 사용하며, 해당 메서드는 반드시 트랜잭션 내에서 실행된다.
 */
@Service
public class InventoryService
    implements CreateInventoryUseCase,
        DeductStockUseCase,
        RestoreStockUseCase,
        GetInventoryUseCase {

  private final InventoryRepositoryPort inventoryRepositoryPort;
  private final EventRepositoryPort eventRepositoryPort;

  public InventoryService(
      InventoryRepositoryPort inventoryRepositoryPort, EventRepositoryPort eventRepositoryPort) {
    this.inventoryRepositoryPort = inventoryRepositoryPort;
    this.eventRepositoryPort = eventRepositoryPort;
  }

  /**
   * {@inheritDoc}
   *
   * <p>이벤트가 없으면 {@link ErrorCode#NOT_FOUND}, 같은 좌석 등급 재고가 이미 있으면 {@link
   * ErrorCode#DUPLICATE_INVENTORY}를 던진다.
   */
  @Override
  @Transactional
  public Inventory createInventory(CreateInventoryCommand command) {
    if (eventRepositoryPort.findById(command.eventId()).isEmpty()) {
      throw new ApiException(ErrorCode.NOT_FOUND, "Event not found: " + command.eventId());
    }
    if (inventoryRepositoryPort
        .findByEventIdAndSeatCategory(command.eventId(), command.seatCategory())
        .isPresent()) {
      throw new ApiException(
          ErrorCode.DUPLICATE_INVENTORY,
          "Inventory already exists for event "
              + command.eventId()
              + " seat "
              + command.seatCategory());
    }
    Inventory inventory =
        Inventory.create(command.eventId(), command.seatCategory(), command.totalQuantity());
    return inventoryRepositoryPort.save(inventory);
  }

  @Override
  @Transactional
  public Inventory deductStock(DeductStockCommand command) {
    Inventory inventory = findForUpdate(command.eventId(), command.seatCategory());
    if (!inventory.getStock().hasAvailable(command.quantity())) {
      throw new ApiException(
          ErrorCode.INSUFFICIENT_STOCK,
          "Insufficient stock: requested="
              + command.quantity()
              + ", remaining="
              + inventory.getStock().remainingQuantity());
    }
    Inventory deducted = inventory.deduct(command.quantity());
    return inventoryRepositoryPort.save(deducted);
  }

  @Override
  @Transactional
  public Inventory restoreStock(RestoreStockCommand command) {
    Inventory inventory = findForUpdate(command.eventId(), command.seatCategory());
    Inventory restored = inventory.restore(command.quantity());
    return inventoryRepositoryPort.save(restored);
  }

  @Override
  @Transactional(readOnly = true)
  public Inventory getInventory(Long eventId, String seatCategory) {
    return inventoryRepositoryPort
        .findByEventIdAndSeatCategory(eventId, seatCategory)
        .orElseThrow(() -> notFound(eventId, seatCategory));
  }

  /** 차감·복원 전용: 비관적 락({@code ForUpdate})으로 재고를 조회한다. 없으면 {@link ErrorCode#NOT_FOUND}. */
  private Inventory findForUpdate(Long eventId, String seatCategory) {
    return inventoryRepositoryPort
        .findByEventIdAndSeatCategoryForUpdate(eventId, seatCategory)
        .orElseThrow(() -> notFound(eventId, seatCategory));
  }

  private static ApiException notFound(Long eventId, String seatCategory) {
    return new ApiException(
        ErrorCode.NOT_FOUND, "Inventory not found for event " + eventId + " seat " + seatCategory);
  }
}
