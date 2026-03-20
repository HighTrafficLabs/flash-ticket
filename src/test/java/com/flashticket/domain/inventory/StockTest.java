package com.flashticket.domain.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class StockTest {

  @Test
  @DisplayName("initialize로 총량과 잔여량이 동일한 Stock을 생성한다")
  void initialize_createsFullStock() {
    Stock stock = Stock.initialize(100);

    assertThat(stock.totalQuantity()).isEqualTo(100);
    assertThat(stock.remainingQuantity()).isEqualTo(100);
  }

  @Test
  @DisplayName("deduct로 잔여량이 차감된 새 Stock을 반환한다")
  void deduct_reducesRemaining() {
    Stock stock = Stock.initialize(100);

    Stock deducted = stock.deduct(3);

    assertThat(deducted.remainingQuantity()).isEqualTo(97);
    assertThat(deducted.totalQuantity()).isEqualTo(100);
  }

  @Test
  @DisplayName("잔여량보다 많이 차감하면 IllegalStateException을 던진다")
  void deduct_whenInsufficient_throws() {
    Stock stock = Stock.initialize(2);

    assertThatThrownBy(() -> stock.deduct(3))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Insufficient stock");
  }

  @Test
  @DisplayName("차감 수량이 0 이하이면 IllegalArgumentException을 던진다")
  void deduct_whenZeroOrNegative_throws() {
    Stock stock = Stock.initialize(10);

    assertThatThrownBy(() -> stock.deduct(0)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> stock.deduct(-1)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  @DisplayName("restore로 잔여량이 복원된 새 Stock을 반환한다")
  void restore_increasesRemaining() {
    Stock stock = new Stock(100, 90);

    Stock restored = stock.restore(5);

    assertThat(restored.remainingQuantity()).isEqualTo(95);
    assertThat(restored.totalQuantity()).isEqualTo(100);
  }

  @Test
  @DisplayName("복원 시 총량을 초과하면 IllegalStateException을 던진다")
  void restore_whenExceedsTotal_throws() {
    Stock stock = new Stock(100, 99);

    assertThatThrownBy(() -> stock.restore(2))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("exceeds total");
  }

  @Test
  @DisplayName("복원 수량이 0 이하이면 IllegalArgumentException을 던진다")
  void restore_whenZeroOrNegative_throws() {
    Stock stock = new Stock(100, 90);

    assertThatThrownBy(() -> stock.restore(0)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  @DisplayName("hasAvailable은 잔여량이 충분하면 true를 반환한다")
  void hasAvailable_whenSufficient_returnsTrue() {
    Stock stock = new Stock(100, 50);

    assertThat(stock.hasAvailable(50)).isTrue();
    assertThat(stock.hasAvailable(51)).isFalse();
  }

  @Test
  @DisplayName("총량이 음수이면 생성할 수 없다")
  void constructor_whenNegativeTotal_throws() {
    assertThatThrownBy(() -> new Stock(-1, 0)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  @DisplayName("잔여량이 총량을 초과하면 생성할 수 없다")
  void constructor_whenRemainingExceedsTotal_throws() {
    assertThatThrownBy(() -> new Stock(10, 11)).isInstanceOf(IllegalArgumentException.class);
  }
}
