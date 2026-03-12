package com.flashticket.adapter.out.id;

import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link SnowflakeIdGenerator} 유일성·순서·워커ID 검증.
 */
class SnowflakeIdGeneratorTest {

  @Test
  @DisplayName("nextId는 양수이고 같은 인스턴스에서 유일하다")
  void nextId_returnsUniquePositiveIds() {
    SnowflakeIdGenerator generator = new SnowflakeIdGenerator(0);
    Set<Long> ids =
        LongStream.range(0, 10_000).map(i -> generator.nextId()).boxed().collect(Collectors.toSet());
    assertThat(ids).hasSize(10_000);
    assertThat(ids).allMatch(id -> id > 0);
  }

  @Test
  @DisplayName("같은 ms 내에서 생성된 ID는 시간순으로 증가한다")
  void nextId_areOrderedByTime() {
    SnowflakeIdGenerator generator = new SnowflakeIdGenerator(0);
    long prev = 0;
    for (int i = 0; i < 100; i++) {
      long id = generator.nextId();
      assertThat(id).isGreaterThan(prev);
      prev = id;
    }
  }

  @Test
  @DisplayName("workerId가 다르면 동일 ms에서도 다른 ID가 나온다")
  void nextId_differentWorkerIds_produceDifferentIds() {
    SnowflakeIdGenerator g0 = new SnowflakeIdGenerator(0);
    SnowflakeIdGenerator g1 = new SnowflakeIdGenerator(1);
    long id0 = g0.nextId();
    long id1 = g1.nextId();
    assertThat(id0).isNotEqualTo(id1);
  }

  @Test
  @DisplayName("workerId가 0–1023 밖이면 생성 시 예외")
  void constructor_invalidWorkerId_throws() {
    assertThatThrownBy(() -> new SnowflakeIdGenerator(-1))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new SnowflakeIdGenerator(1024))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
