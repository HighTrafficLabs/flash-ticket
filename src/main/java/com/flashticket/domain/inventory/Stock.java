package com.flashticket.domain.inventory;

/**
 * 재고 수량 값 객체.
 *
 * <p>총 수량과 잔여 수량을 불변으로 표현한다. 차감·복원은 새로운 {@link Stock} 인스턴스를 반환한다.
 */
public record Stock(int totalQuantity, int remainingQuantity) {

  public Stock {
    if (totalQuantity < 0) {
      throw new IllegalArgumentException("totalQuantity must be non-negative");
    }
    if (remainingQuantity < 0) {
      throw new IllegalArgumentException("remainingQuantity must be non-negative");
    }
    if (remainingQuantity > totalQuantity) {
      throw new IllegalArgumentException("remainingQuantity must not exceed totalQuantity");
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
   * 요청 수량만큼 차감 가능한지 확인한다.
   *
   * @param quantity 차감 요청 수량
   * @return 잔여량이 요청 수량 이상이면 {@code true}
   */
  public boolean hasAvailable(int quantity) {
    return remainingQuantity >= quantity;
  }

  /**
   * 요청 수량만큼 차감한 새 {@link Stock}을 반환한다.
   *
   * @param quantity 차감 수량 (1 이상, 잔여량 이하여야 함)
   * @return 차감된 {@link Stock}
   * @throws IllegalArgumentException 수량이 유효하지 않은 경우
   */
  public Stock deduct(int quantity) {
    if (quantity <= 0) {
      throw new IllegalArgumentException("deduct quantity must be positive");
    }
    if (!hasAvailable(quantity)) {
      throw new IllegalStateException(
          "Insufficient stock: requested=" + quantity + ", remaining=" + remainingQuantity);
    }
    return new Stock(totalQuantity, remainingQuantity - quantity);
  }

  /**
   * 요청 수량만큼 복원한 새 {@link Stock}을 반환한다.
   *
   * @param quantity 복원 수량 (1 이상, 총 수량 초과 불가)
   * @return 복원된 {@link Stock}
   * @throws IllegalArgumentException 수량이 유효하지 않은 경우
   */
  public Stock restore(int quantity) {
    if (quantity <= 0) {
      throw new IllegalArgumentException("restore quantity must be positive");
    }
    if (remainingQuantity + quantity > totalQuantity) {
      throw new IllegalStateException(
          "Restored quantity exceeds total: restored="
              + (remainingQuantity + quantity)
              + ", total="
              + totalQuantity);
    }
    return new Stock(totalQuantity, remainingQuantity + quantity);
  }
}
