package com.flashticket.adapter.in.web.inventory.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** 재고 생성 요청 DTO. */
public record InventoryCreateRequest(
    @NotNull Long eventId, @NotBlank String seatCategory, @Min(1) int totalQuantity) {}
