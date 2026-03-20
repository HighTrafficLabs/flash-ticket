package com.flashticket.adapter.out.persistence.inventory;

import com.flashticket.domain.inventory.Inventory;
import com.flashticket.domain.inventory.Stock;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * Inventory 도메인의 JPA 엔티티 표현.
 *
 * <p>도메인 모델 {@link Inventory}와의 변환만 담당하며, 비즈니스 로직은 포함하지 않는다.
 */
@Entity
@Table(
    name = "inventories",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uk_inventories_event_seat",
            columnNames = {"event_id", "seat_category"}))
public class InventoryJpaEntity {

  @Id private Long id;

  @Column(name = "event_id", nullable = false)
  private Long eventId;

  @Column(name = "seat_category", nullable = false)
  private String seatCategory;

  @Column(name = "total_quantity", nullable = false)
  private int totalQuantity;

  @Column(name = "remaining_quantity", nullable = false)
  private int remainingQuantity;

  protected InventoryJpaEntity() {
    // for JPA
  }

  private InventoryJpaEntity(
      Long id, Long eventId, String seatCategory, int totalQuantity, int remainingQuantity) {
    this.id = id;
    this.eventId = eventId;
    this.seatCategory = seatCategory;
    this.totalQuantity = totalQuantity;
    this.remainingQuantity = remainingQuantity;
  }

  public static InventoryJpaEntity fromDomain(Inventory inventory) {
    return new InventoryJpaEntity(
        inventory.getId(),
        inventory.getEventId(),
        inventory.getSeatCategory(),
        inventory.getStock().totalQuantity(),
        inventory.getStock().remainingQuantity());
  }

  public Inventory toDomain() {
    return Inventory.reconstitute(
        id, eventId, seatCategory, new Stock(totalQuantity, remainingQuantity));
  }

  public Long getId() {
    return id;
  }
}
