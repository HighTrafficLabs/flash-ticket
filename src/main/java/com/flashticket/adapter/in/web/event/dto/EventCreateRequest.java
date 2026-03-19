package com.flashticket.adapter.in.web.event.dto;

import com.flashticket.domain.event.EventStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.ZonedDateTime;

/**
 * 이벤트 생성 요청 DTO.
 *
 * <p>HTTP 계층에서 들어오는 입력을 표현하며, 도메인에 전달되기 전 기본적인 형식 검증을 수행한다.
 */
public record EventCreateRequest(
    @NotBlank @Size(max = 200) String title,
    @Size(max = 2000) String description,
    @NotNull ZonedDateTime startAt,
    @NotNull ZonedDateTime endAt,
    @NotNull EventStatus status) {}
