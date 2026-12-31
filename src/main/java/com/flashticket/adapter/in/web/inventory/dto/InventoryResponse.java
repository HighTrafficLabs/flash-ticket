package com.flashticket.adapter.in.web.inventory.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.flashticket.domain.inventory.Inventory;

/** 재고 응답 DTO. ID는 JavaScript의 안전한 정수 범위(2^53)를 넘으므로 문자열로 내보낸다. */
public record InventoryResponse(
    @JsonFormat(shape = JsonFormat.Shape.STRING) Long id,
    @JsonFormat(shape = JsonFormat.Shape.STRING) Long eventId,
    String seatCategory,
    int totalQuantity,
    int remainingQuantity) {

  public static InventoryResponse from(Inventory inventory) {
    return new InventoryResponse(
        inventory.getId(),
        inventory.getEventId(),
        inventory.getSeatCategory(),
        inventory.getStock().totalQuantity(),
        inventory.getStock().remainingQuantity());
  }
}
