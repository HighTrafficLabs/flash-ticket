package com.flashticket.adapter.in.web.inventory.dto;

import com.flashticket.domain.inventory.Inventory;

/** 재고 응답 DTO. */
public record InventoryResponse(
    Long id, Long eventId, String seatCategory, int totalQuantity, int remainingQuantity) {

  public static InventoryResponse from(Inventory inventory) {
    return new InventoryResponse(
        inventory.getId(),
        inventory.getEventId(),
        inventory.getSeatCategory(),
        inventory.getStock().totalQuantity(),
        inventory.getStock().remainingQuantity());
  }
}
