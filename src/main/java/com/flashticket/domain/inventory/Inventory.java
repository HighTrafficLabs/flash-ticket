package com.flashticket.domain.inventory;

import java.util.Objects;

/**
 * 재고 도메인 모델.
 *
 * <p>이벤트별·좌석 등급별 재고 수량을 관리하며, 차감·복원은 새로운 인스턴스를 반환한다 (불변).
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
   * @param seatCategory 좌석 등급
   * @param totalQuantity 총 수량 (1 이상)
   * @return 생성된 {@link Inventory}
   * @throws IllegalArgumentException 수량이 0 이하인 경우
   */
  public static Inventory create(Long eventId, String seatCategory, int totalQuantity) {
    Objects.requireNonNull(eventId, "eventId must not be null");
    if (seatCategory == null || seatCategory.trim().isEmpty()) {
      throw new IllegalArgumentException("seatCategory must not be blank");
    }
    if (totalQuantity <= 0) {
      throw new IllegalArgumentException("totalQuantity must be positive");
    }
    return new Inventory(
        null, eventId, seatCategory.trim(), new Stock(totalQuantity, totalQuantity));
  }

  /**
   * 이미 저장된 재고를 복원한다.
   *
   * @param id 재고 ID
   * @param eventId 이벤트 ID
   * @param seatCategory 좌석 등급
   * @param stock 재고 수량 값 객체
   * @return 복원된 {@link Inventory}
   */
  public static Inventory reconstitute(Long id, Long eventId, String seatCategory, Stock stock) {
    return new Inventory(id, eventId, seatCategory, stock);
  }

  /**
   * 현재 재고에 ID를 부여한 새 인스턴스를 반환한다.
   *
   * @param id 부여할 재고 ID
   * @return ID가 부여된 새 {@link Inventory}
   */
  public Inventory withId(long id) {
    return new Inventory(id, this.eventId, this.seatCategory, this.stock);
  }

  /**
   * 수량을 차감한 새 {@link Inventory}를 반환한다.
   *
   * @param quantity 차감 수량
   * @return 차감된 {@link Inventory}
   * @throws IllegalArgumentException 수량이 유효하지 않은 경우
   */
  public Inventory deduct(int quantity) {
    return new Inventory(this.id, this.eventId, this.seatCategory, this.stock.deduct(quantity));
  }

  /**
   * 수량을 복원한 새 {@link Inventory}를 반환한다.
   *
   * @param quantity 복원 수량
   * @return 복원된 {@link Inventory}
   * @throws IllegalArgumentException 복원 수량이 0 이하인 경우
   * @throws IllegalStateException 복원 후 잔여량이 총량을 초과하는 경우 ({@link Stock#restore})
   */
  public Inventory restore(int quantity) {
    return new Inventory(this.id, this.eventId, this.seatCategory, this.stock.restore(quantity));
  }

  /** 재고 ID. 아직 저장 전이면 null 일 수 있다. */
  public Long getId() {
    return id;
  }

  /** 이벤트 ID. */
  public Long getEventId() {
    return eventId;
  }

  /** 좌석 등급. */
  public String getSeatCategory() {
    return seatCategory;
  }

  /** 재고 수량 값 객체. */
  public Stock getStock() {
    return stock;
  }
}
