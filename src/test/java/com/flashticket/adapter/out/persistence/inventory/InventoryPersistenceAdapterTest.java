package com.flashticket.adapter.out.persistence.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.flashticket.adapter.out.id.SnowflakeIdGenerator;
import com.flashticket.adapter.out.persistence.event.EventJpaEntity;
import com.flashticket.adapter.out.persistence.event.EventJpaRepository;
import com.flashticket.domain.event.EventStatus;
import com.flashticket.domain.inventory.Inventory;
import com.flashticket.domain.inventory.Stock;
import com.flashticket.support.EventFixture;
import com.flashticket.support.TestcontainersConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/** {@link InventoryPersistenceAdapter}의 저장·조회·비관적 락 동작을 검증하는 테스트. */
@DataJpaTest
@Import({InventoryPersistenceAdapter.class, SnowflakeIdGenerator.class, TestcontainersConfig.class})
class InventoryPersistenceAdapterTest {

  @Autowired private InventoryPersistenceAdapter adapter;
  @Autowired private EventJpaRepository eventJpaRepository;
  @Autowired private JdbcTemplate jdbcTemplate;

  @Test
  @DisplayName("재고를 저장하고 ID로 조회할 수 있다")
  void saveAndFindById() {
    createEvent(100L);
    Inventory inventory = Inventory.create(100L, "VIP", 500);

    Inventory saved = adapter.save(inventory);

    assertThat(saved.getId()).isNotNull().isGreaterThan(1L << 20);
    assertThat(saved.getEventId()).isEqualTo(100L);
    assertThat(saved.getSeatCategory()).isEqualTo("VIP");
    assertThat(saved.getStock().totalQuantity()).isEqualTo(500);
    assertThat(saved.getStock().remainingQuantity()).isEqualTo(500);

    assertThat(adapter.findById(saved.getId()))
        .isPresent()
        .get()
        .satisfies(
            found -> {
              assertThat(found.getId()).isEqualTo(saved.getId());
              assertThat(found.getEventId()).isEqualTo(100L);
              assertThat(found.getSeatCategory()).isEqualTo("VIP");
              assertThat(found.getStock()).isEqualTo(new Stock(500, 500));
            });
  }

  @Test
  @DisplayName("이벤트 ID와 좌석 등급으로 조회할 수 있다")
  void findByEventIdAndSeatCategory() {
    createEvent(200L);
    Inventory inventory = Inventory.create(200L, "GENERAL", 1000);
    adapter.save(inventory);

    assertThat(adapter.findByEventIdAndSeatCategory(200L, "GENERAL"))
        .isPresent()
        .get()
        .satisfies(
            found -> {
              assertThat(found.getEventId()).isEqualTo(200L);
              assertThat(found.getSeatCategory()).isEqualTo("GENERAL");
              assertThat(found.getStock().totalQuantity()).isEqualTo(1000);
            });
  }

  @Test
  @DisplayName("존재하지 않는 이벤트·좌석 등급 조회 시 빈 Optional을 반환한다")
  void findByEventIdAndSeatCategory_whenNotFound_returnsEmpty() {
    assertThat(adapter.findByEventIdAndSeatCategory(999L, "VIP")).isEmpty();
  }

  @Test
  @DisplayName("비관적 락으로 재고를 조회할 수 있다")
  void findByIdForUpdate() {
    createEvent(300L);
    Inventory saved = adapter.save(Inventory.create(300L, "VIP", 100));

    assertThat(adapter.findByIdForUpdate(saved.getId()))
        .isPresent()
        .get()
        .satisfies(
            found -> {
              assertThat(found.getId()).isEqualTo(saved.getId());
              assertThat(found.getStock().remainingQuantity()).isEqualTo(100);
            });
  }

  @Test
  @DisplayName("차감 후 저장하면 잔여량이 반영된다")
  void saveAfterDeduct_updatesRemainingQuantity() {
    createEvent(400L);
    Inventory saved = adapter.save(Inventory.create(400L, "VIP", 100));

    Inventory deducted = saved.deduct(3);
    Inventory updated = adapter.save(deducted);

    assertThat(updated.getStock().remainingQuantity()).isEqualTo(97);
    assertThat(updated.getStock().totalQuantity()).isEqualTo(100);

    assertThat(adapter.findById(saved.getId()))
        .isPresent()
        .get()
        .satisfies(found -> assertThat(found.getStock().remainingQuantity()).isEqualTo(97));
  }

  @Test
  @DisplayName("잔여 수량이 음수인 행은 DB 제약으로 거부된다")
  void insertNegativeRemainingQuantity_rejectedByCheckConstraint() {
    createEvent(500L);

    assertThatThrownBy(
            () ->
                jdbcTemplate.update(
                    "INSERT INTO inventories"
                        + " (id, event_id, seat_category, total_quantity, remaining_quantity)"
                        + " VALUES (?, ?, ?, ?, ?)",
                    1L,
                    500L,
                    "VIP",
                    10,
                    -1))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("ck_inventories_remaining_quantity");
  }

  @Test
  @DisplayName("존재하지 않는 이벤트의 재고는 DB 외래 키로 거부된다")
  void insertInventoryOfMissingEvent_rejectedByForeignKey() {
    assertThatThrownBy(
            () ->
                jdbcTemplate.update(
                    "INSERT INTO inventories"
                        + " (id, event_id, seat_category, total_quantity, remaining_quantity)"
                        + " VALUES (?, ?, ?, ?, ?)",
                    1L,
                    999L,
                    "VIP",
                    10,
                    10))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("fk_inventories_event");
  }

  private void createEvent(long eventId) {
    eventJpaRepository.saveAndFlush(
        EventJpaEntity.fromDomain(EventFixture.event(EventStatus.PUBLISHED).withId(eventId)));
  }
}
