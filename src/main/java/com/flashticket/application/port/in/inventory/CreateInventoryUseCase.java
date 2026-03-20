package com.flashticket.application.port.in.inventory;

import com.flashticket.domain.inventory.Inventory;

/** 재고 생성 인바운드 포트. */
public interface CreateInventoryUseCase {

  Inventory createInventory(CreateInventoryCommand command);

  record CreateInventoryCommand(Long eventId, String seatCategory, int totalQuantity) {}
}
