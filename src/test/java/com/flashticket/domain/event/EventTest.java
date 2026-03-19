package com.flashticket.domain.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.ZonedDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class EventTest {

  @Test
  @DisplayName("이벤트 생성 시 제목, 시작/종료 시간이 필수이고 종료 시간이 시작 시간 이후여야 한다")
  void createEvent_withValidArguments_succeeds() {
    ZonedDateTime startAt = ZonedDateTime.now().plusDays(1);
    ZonedDateTime endAt = startAt.plusHours(2);

    Event event = Event.create("콘서트", "설명", startAt, endAt, EventStatus.PUBLISHED);

    assertThat(event.getTitle()).isEqualTo("콘서트");
    assertThat(event.getStartAt()).isEqualTo(startAt);
    assertThat(event.getEndAt()).isEqualTo(endAt);
    assertThat(event.getStatus()).isEqualTo(EventStatus.PUBLISHED);
  }

  @Test
  @DisplayName("제목이 비어 있으면 이벤트를 생성할 수 없다")
  void createEvent_withBlankTitle_throwsException() {
    ZonedDateTime startAt = ZonedDateTime.now().plusDays(1);
    ZonedDateTime endAt = startAt.plusHours(2);

    assertThatThrownBy(() -> Event.create(" ", "설명", startAt, endAt, EventStatus.DRAFT))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  @DisplayName("종료 시간이 시작 시간보다 이전이면 이벤트를 생성할 수 없다")
  void createEvent_withEndBeforeStart_throwsException() {
    ZonedDateTime startAt = ZonedDateTime.now().plusDays(1);
    ZonedDateTime endAt = startAt.minusHours(1);

    assertThatThrownBy(() -> Event.create("콘서트", "설명", startAt, endAt, EventStatus.DRAFT))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
