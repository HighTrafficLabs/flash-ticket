package com.flashticket.domain.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class InventoryTest {

  @Test
  @DisplayName("create로 이벤트·좌석등급·총량이 설정된 Inventory를 생성한다")
  void create_initializesWithFullStock() {
    Inventory inventory = Inventory.create(100L, "VIP", 500);

    assertThat(inventory.getId()).isNull();
    assertThat(inventory.getEventId()).isEqualTo(100L);
    assertThat(inventory.getSeatCategory()).isEqualTo("VIP");
    assertThat(inventory.getStock().totalQuantity()).isEqualTo(500);
    assertThat(inventory.getStock().remainingQuantity()).isEqualTo(500);
  }

  @Test
  @DisplayName("deduct로 재고가 차감된 새 Inventory를 반환한다")
  void deduct_returnsNewInventoryWithReducedStock() {
    Inventory inventory = Inventory.create(100L, "VIP", 500).withId(1L);

    Inventory deducted = inventory.deduct(3);

    assertThat(deducted.getStock().remainingQuantity()).isEqualTo(497);
    assertThat(deducted.getId()).isEqualTo(1L);
    assertThat(deducted.getEventId()).isEqualTo(100L);
  }

  @Test
  @DisplayName("restore로 재고가 복원된 새 Inventory를 반환한다")
  void restore_returnsNewInventoryWithRestoredStock() {
    Inventory inventory = Inventory.reconstitute(1L, 100L, "VIP", new Stock(500, 490));

    Inventory restored = inventory.restore(5);

    assertThat(restored.getStock().remainingQuantity()).isEqualTo(495);
  }

  @Test
  @DisplayName("restore 시 총량을 초과하면 Stock 불변식 위반으로 IllegalStateException이 발생한다")
  void restore_whenExceedsTotal_throws() {
    Inventory inventory = Inventory.reconstitute(1L, 100L, "VIP", new Stock(100, 99));

    assertThatThrownBy(() -> inventory.restore(2))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("exceeds total");
  }

  @Test
  @DisplayName("reconstitute로 저장된 Inventory를 복원한다")
  void reconstitute_restoresFromPersistence() {
    Stock stock = new Stock(500, 300);
    Inventory inventory = Inventory.reconstitute(1L, 100L, "GENERAL", stock);

    assertThat(inventory.getId()).isEqualTo(1L);
    assertThat(inventory.getEventId()).isEqualTo(100L);
    assertThat(inventory.getSeatCategory()).isEqualTo("GENERAL");
    assertThat(inventory.getStock()).isEqualTo(stock);
  }

  @Test
  @DisplayName("withId로 ID가 부여된 새 Inventory를 반환한다")
  void withId_assignsId() {
    Inventory inventory = Inventory.create(100L, "VIP", 500);

    Inventory withId = inventory.withId(42L);

    assertThat(withId.getId()).isEqualTo(42L);
    assertThat(withId.getEventId()).isEqualTo(100L);
  }

  @Test
  @DisplayName("eventId가 null이면 생성할 수 없다")
  void create_whenNullEventId_throws() {
    assertThatThrownBy(() -> Inventory.create(null, "VIP", 100))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  @DisplayName("seatCategory가 공백이면 생성할 수 없다")
  void create_whenBlankSeatCategory_throws() {
    assertThatThrownBy(() -> Inventory.create(100L, "  ", 100))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  @DisplayName("총량이 0 이하이면 생성할 수 없다")
  void create_whenZeroOrNegativeQuantity_throws() {
    assertThatThrownBy(() -> Inventory.create(100L, "VIP", 0))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> Inventory.create(100L, "VIP", -1))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
