package com.flashticket.application.port.in.inventory;

import com.flashticket.domain.inventory.Inventory;

/** 재고 복원 인바운드 포트. */
public interface RestoreStockUseCase {

  Inventory restoreStock(RestoreStockCommand command);

  record RestoreStockCommand(Long eventId, String seatCategory, int quantity) {}
}
