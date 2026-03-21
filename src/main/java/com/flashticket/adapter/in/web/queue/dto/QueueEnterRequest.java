package com.flashticket.adapter.in.web.queue.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** 대기열 진입 요청 DTO. */
public record QueueEnterRequest(@NotNull @Positive Long eventId, @NotNull @Positive Long userId) {}
