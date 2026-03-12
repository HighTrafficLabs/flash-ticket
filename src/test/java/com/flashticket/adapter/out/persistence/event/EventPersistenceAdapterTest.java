package com.flashticket.adapter.out.persistence.event;

import com.flashticket.domain.event.Event;
import com.flashticket.domain.event.EventStatus;
import java.time.ZonedDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link EventPersistenceAdapter}의 기본 저장·조회 동작을 검증하는 테스트.
 *
 * <p>Spring Boot 컨텍스트와 H2 인메모리 DB, Spring Data JPA 자동 구성을 사용한다.
 */
@SpringBootTest
class EventPersistenceAdapterTest {

  @Autowired private EventPersistenceAdapter eventPersistenceAdapter;

  @Test
  @DisplayName("이벤트를 저장하고 ID로 조회할 수 있다")
  void saveAndFindById() {
    ZonedDateTime startAt = ZonedDateTime.now().plusDays(1);
    ZonedDateTime endAt = startAt.plusHours(2);
    Event event = Event.create("콘서트", "설명", startAt, endAt, EventStatus.PUBLISHED);

    Event saved = eventPersistenceAdapter.save(event);

    assertThat(saved.getId()).isNotNull().isGreaterThan(1L << 20); // Snowflake 스타일 ID
    assertThat(saved.getTitle()).isEqualTo("콘서트");

    Event found =
        eventPersistenceAdapter
            .findById(saved.getId())
            .orElseThrow(() -> new AssertionError("Event not found"));

    assertThat(found.getId()).isEqualTo(saved.getId());
    assertThat(found.getTitle()).isEqualTo("콘서트");
    assertThat(found.getStartAt()).isEqualTo(startAt);
    assertThat(found.getEndAt()).isEqualTo(endAt);
  }
}
