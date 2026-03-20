package com.flashticket.application.port.out.inventory;

import com.flashticket.domain.inventory.Inventory;
import java.util.Optional;

/**
 * Inventory 도메인에 대한 영속성 포트.
 *
 * <p>도메인 계층은 이 포트를 통해서만 재고를 저장·조회한다.
 */
public interface InventoryRepositoryPort {

  Inventory save(Inventory inventory);

  Optional<Inventory> findById(Long id);

  Optional<Inventory> findByIdForUpdate(Long id);

  Optional<Inventory> findByEventIdAndSeatCategory(Long eventId, String seatCategory);

  Optional<Inventory> findByEventIdAndSeatCategoryForUpdate(Long eventId, String seatCategory);
}
