package com.flashticket.adapter.out.persistence.inventory;

import com.flashticket.application.port.out.IdGeneratorPort;
import com.flashticket.application.port.out.inventory.InventoryRepositoryPort;
import com.flashticket.domain.inventory.Inventory;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Inventory 도메인의 JPA 기반 영속성 어댑터.
 *
 * <p>애플리케이션 계층의 {@link InventoryRepositoryPort}를 구현하여 JPA 리포지토리를 통해 DB에 접근한다. 비관적 락 메서드를 통해 동시 재고
 * 차감 시 정합성을 보장한다.
 */
@Component
public class InventoryPersistenceAdapter implements InventoryRepositoryPort {

  private final InventoryJpaRepository inventoryJpaRepository;
  private final IdGeneratorPort idGeneratorPort;

  public InventoryPersistenceAdapter(
      InventoryJpaRepository inventoryJpaRepository, IdGeneratorPort idGeneratorPort) {
    this.inventoryJpaRepository = inventoryJpaRepository;
    this.idGeneratorPort = idGeneratorPort;
  }

  @Override
  public Inventory save(Inventory inventory) {
    Inventory toSave = inventory;
    if (inventory.getId() == null) {
      toSave = inventory.withId(idGeneratorPort.nextId());
    }
    InventoryJpaEntity entity = InventoryJpaEntity.fromDomain(toSave);
    InventoryJpaEntity saved = inventoryJpaRepository.save(entity);
    return saved.toDomain();
  }

  @Override
  public Optional<Inventory> findById(Long id) {
    return inventoryJpaRepository.findById(id).map(InventoryJpaEntity::toDomain);
  }

  @Override
  public Optional<Inventory> findByIdForUpdate(Long id) {
    return inventoryJpaRepository.findByIdForUpdate(id).map(InventoryJpaEntity::toDomain);
  }

  @Override
  public Optional<Inventory> findByEventIdAndSeatCategory(Long eventId, String seatCategory) {
    return inventoryJpaRepository
        .findByEventIdAndSeatCategory(eventId, seatCategory)
        .map(InventoryJpaEntity::toDomain);
  }

  @Override
  public Optional<Inventory> findByEventIdAndSeatCategoryForUpdate(
      Long eventId, String seatCategory) {
    return inventoryJpaRepository
        .findByEventIdAndSeatCategoryForUpdate(eventId, seatCategory)
        .map(InventoryJpaEntity::toDomain);
  }
}
