package com.flashticket.adapter.out.persistence.event;

import static org.assertj.core.api.Assertions.assertThat;

import com.flashticket.adapter.out.id.SnowflakeIdGenerator;
import com.flashticket.domain.event.Event;
import com.flashticket.domain.event.EventStatus;
import com.flashticket.support.TestcontainersConfig;
import java.time.ZonedDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

/**
 * {@link EventPersistenceAdapter}의 기본 저장·조회 동작을 검증하는 테스트.
 *
 * <p>{@link DataJpaTest}로 JPA 관련 빈만 로드하고, {@link Import}로 영속성 어댑터와 ID 생성기를 수동 등록한다.
 */
@DataJpaTest
@Import({EventPersistenceAdapter.class, SnowflakeIdGenerator.class, TestcontainersConfig.class})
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

    assertThat(eventPersistenceAdapter.findById(saved.getId()))
        .isPresent()
        .get()
        .satisfies(
            found -> {
              assertThat(found.getId()).isEqualTo(saved.getId());
              assertThat(found.getTitle()).isEqualTo("콘서트");
              assertThat(found.getStartAt()).isEqualTo(startAt);
              assertThat(found.getEndAt()).isEqualTo(endAt);
            });
  }
}
