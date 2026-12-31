package com.flashticket.adapter.out.redis.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.spy;

import com.flashticket.domain.event.Event;
import com.flashticket.domain.event.EventStatus;
import com.flashticket.support.EventFixture;
import com.flashticket.support.IntegrationTest;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;

/** {@link EventRedisCacheAdapter}의 저장 형식과 만료를 실제 Redis에서 검증하는 통합 테스트. */
@IntegrationTest
class EventRedisCacheAdapterTest {

  private static final long EVENT_ID = 7L;
  private static final String KEY = "event:7";

  @Autowired private EventRedisCacheAdapter eventRedisCacheAdapter;
  @Autowired private StringRedisTemplate redisTemplate;

  @BeforeEach
  void clearCache() {
    redisTemplate.delete(KEY);
  }

  @Test
  @DisplayName("put — 저장한 이벤트를 그대로 돌려주고, 기본 설정에서는 60초 안에 만료된다")
  void put_storesEventWithDefaultTtl() {
    Event event = EventFixture.event(EventStatus.PUBLISHED).withId(EVENT_ID);

    eventRedisCacheAdapter.put(event);

    assertThat(eventRedisCacheAdapter.findById(EVENT_ID))
        .get()
        .usingRecursiveComparison()
        .isEqualTo(event);
    assertThat(redisTemplate.getExpire(KEY)).isBetween(1L, 60L);
  }

  @Test
  @DisplayName("put — 만료 시간은 설정값을 따른다")
  void put_usesConfiguredTtl() {
    new EventRedisCacheAdapter(redisTemplate, 5)
        .put(EventFixture.event(EventStatus.PUBLISHED).withId(EVENT_ID));

    assertThat(redisTemplate.getExpire(KEY)).isBetween(1L, 5L);
  }

  @Test
  @DisplayName("put — 별도의 만료 설정 명령이 실패하는 상황에서도 만료되지 않는 키를 남기지 않는다")
  void put_neverLeavesKeyWithoutTtl() {
    StringRedisTemplate failingExpire = spy(redisTemplate);
    doThrow(new RedisConnectionFailureException("connection lost"))
        .when(failingExpire)
        .expire(any(), any(Duration.class));

    new EventRedisCacheAdapter(failingExpire, 60)
        .put(EventFixture.event(EventStatus.PUBLISHED).withId(EVENT_ID));

    assertThat(redisTemplate.hasKey(KEY)).isTrue();
    assertThat(redisTemplate.getExpire(KEY)).isPositive();
  }

  @ParameterizedTest
  @ValueSource(longs = {0, -1})
  @DisplayName("만료 시간이 0 이하이면 캐시가 꺼진 채 기동되지 않도록 거부한다")
  void constructor_whenTtlNotPositive_throws(long ttlSeconds) {
    assertThatThrownBy(() -> new EventRedisCacheAdapter(redisTemplate, ttlSeconds))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("app.event.cache-ttl-seconds");
  }
}
