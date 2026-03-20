package com.flashticket.adapter.in.web.inventory.dto;

import jakarta.validation.constraints.Min;

/** 재고 차감/복원 요청 DTO. */
public record StockQuantityRequest(@Min(1) int quantity) {}
