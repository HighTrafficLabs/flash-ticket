package com.flashticket.application.port.in.inventory;

import com.flashticket.domain.inventory.Inventory;

/** 재고 조회 인바운드 포트. */
public interface GetInventoryUseCase {

  Inventory getInventory(Long eventId, String seatCategory);
}
