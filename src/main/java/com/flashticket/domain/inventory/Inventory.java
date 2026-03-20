package com.flashticket.domain.inventory;

import java.util.Objects;

/**
 * 재고 도메인 모델.
 *
 * <p>이벤트의 좌석 등급별 재고를 표현한다. 차감·복원 시 새 인스턴스를 반환하는 불변 설계이며, 수량 불변식은 {@link Stock} 값 객체에 위임한다.
 */
public class Inventory {

  private final Long id;
  private final Long eventId;
  private final String seatCategory;
  private final Stock stock;

  private Inventory(Long id, Long eventId, String seatCategory, Stock stock) {
    this.id = id;
    this.eventId = eventId;
    this.seatCategory = seatCategory;
    this.stock = stock;
  }

  /**
   * 새로운 재고를 생성한다.
   *
   * @param eventId 이벤트 ID
   * @param seatCategory 좌석 등급 (예: "VIP", "GENERAL")
   * @param totalQuantity 총 수량
   * @return 생성된 Inventory
   */
  public static Inventory create(Long eventId, String seatCategory, int totalQuantity) {
    Objects.requireNonNull(eventId, "eventId must not be null");
    if (seatCategory == null || seatCategory.isBlank()) {
      throw new IllegalArgumentException("seatCategory must not be blank");
    }
    if (totalQuantity <= 0) {
      throw new IllegalArgumentException("totalQuantity must be > 0");
    }
    return new Inventory(null, eventId, seatCategory.trim(), Stock.initialize(totalQuantity));
  }

  /**
   * 저장된 재고를 복원한다.
   *
   * @param id 재고 ID
   * @param eventId 이벤트 ID
   * @param seatCategory 좌석 등급
   * @param stock 수량 정보
   * @return 복원된 Inventory
   */
  public static Inventory reconstitute(Long id, Long eventId, String seatCategory, Stock stock) {
    return new Inventory(id, eventId, seatCategory, stock);
  }

  /**
   * ID를 부여한 새 인스턴스를 반환한다.
   *
   * @param id 부여할 ID
   * @return ID가 부여된 Inventory
   */
  public Inventory withId(long id) {
    return new Inventory(id, this.eventId, this.seatCategory, this.stock);
  }

  /**
   * 재고를 차감한 새 인스턴스를 반환한다.
   *
   * @param quantity 차감 수량
   * @return 차감된 Inventory
   */
  public Inventory deduct(int quantity) {
    return new Inventory(this.id, this.eventId, this.seatCategory, this.stock.deduct(quantity));
  }

  /**
   * 재고를 복원한 새 인스턴스를 반환한다.
   *
   * @param quantity 복원 수량
   * @return 복원된 Inventory
   */
  public Inventory restore(int quantity) {
    return new Inventory(this.id, this.eventId, this.seatCategory, this.stock.restore(quantity));
  }

  public Long getId() {
    return id;
  }

  public Long getEventId() {
    return eventId;
  }

  public String getSeatCategory() {
    return seatCategory;
  }

  public Stock getStock() {
    return stock;
  }
}
