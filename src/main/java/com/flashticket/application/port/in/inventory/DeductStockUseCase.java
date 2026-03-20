package com.flashticket.application.port.in.inventory;

import com.flashticket.domain.inventory.Inventory;

/** 재고 차감 인바운드 포트. */
public interface DeductStockUseCase {

  Inventory deductStock(DeductStockCommand command);

  record DeductStockCommand(Long eventId, String seatCategory, int quantity) {}
}
