package com.flashticket.domain.inventory;

/**
 * 재고 수량 값 객체.
 *
 * <p>총량과 잔여량의 관계를 캡슐화하며, 음수 재고 방지·총량 초과 방지 불변식을 보장한다.
 */
public record Stock(int totalQuantity, int remainingQuantity) {

  public Stock {
    if (totalQuantity < 0) {
      throw new IllegalArgumentException("totalQuantity must be >= 0");
    }
    if (remainingQuantity < 0) {
      throw new IllegalArgumentException("remainingQuantity must be >= 0");
    }
    if (remainingQuantity > totalQuantity) {
      throw new IllegalArgumentException(
          "remainingQuantity cannot exceed totalQuantity: remaining="
              + remainingQuantity
              + ", total="
              + totalQuantity);
    }
  }

  /**
   * 총량과 동일한 잔여량으로 초기화한다.
   *
   * @param totalQuantity 총 수량
   * @return 초기화된 Stock
   */
  public static Stock initialize(int totalQuantity) {
    return new Stock(totalQuantity, totalQuantity);
  }

  /**
   * 수량을 차감한 새 Stock을 반환한다.
   *
   * @param quantity 차감할 수량 (양수)
   * @return 차감된 Stock
   * @throws IllegalArgumentException 수량이 0 이하일 때
   * @throws IllegalStateException 잔여량 부족 시
   */
  public Stock deduct(int quantity) {
    if (quantity <= 0) {
      throw new IllegalArgumentException("deduct quantity must be > 0");
    }
    if (quantity > remainingQuantity) {
      throw new IllegalStateException(
          "Insufficient stock: requested=" + quantity + ", remaining=" + remainingQuantity);
    }
    return new Stock(totalQuantity, remainingQuantity - quantity);
  }

  /**
   * 수량을 복원한 새 Stock을 반환한다.
   *
   * @param quantity 복원할 수량 (양수)
   * @return 복원된 Stock
   * @throws IllegalArgumentException 수량이 0 이하일 때
   * @throws IllegalStateException 복원 후 총량 초과 시
   */
  public Stock restore(int quantity) {
    if (quantity <= 0) {
      throw new IllegalArgumentException("restore quantity must be > 0");
    }
    int restored = remainingQuantity + quantity;
    if (restored > totalQuantity) {
      throw new IllegalStateException(
          "Restored quantity exceeds total: restored=" + restored + ", total=" + totalQuantity);
    }
    return new Stock(totalQuantity, restored);
  }

  /**
   * 잔여량이 요청 수량 이상인지 확인한다.
   *
   * @param quantity 확인할 수량
   * @return 가용 여부
   */
  public boolean hasAvailable(int quantity) {
    return remainingQuantity >= quantity;
  }
}
