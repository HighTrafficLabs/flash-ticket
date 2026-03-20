package com.flashticket.adapter.out.persistence.inventory;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Inventory JPA 리포지토리.
 *
 * <p>비관적 락 메서드를 제공하여 동시 재고 차감 시 정합성을 보장한다.
 */
public interface InventoryJpaRepository extends JpaRepository<InventoryJpaEntity, Long> {

  Optional<InventoryJpaEntity> findByEventIdAndSeatCategory(Long eventId, String seatCategory);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT i FROM InventoryJpaEntity i WHERE i.id = :id")
  Optional<InventoryJpaEntity> findByIdForUpdate(@Param("id") Long id);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      "SELECT i FROM InventoryJpaEntity i WHERE i.eventId = :eventId AND i.seatCategory ="
          + " :seatCategory")
  Optional<InventoryJpaEntity> findByEventIdAndSeatCategoryForUpdate(
      @Param("eventId") Long eventId, @Param("seatCategory") String seatCategory);
}
