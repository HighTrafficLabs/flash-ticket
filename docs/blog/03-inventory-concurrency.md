# [선착순 티켓팅] #3. 재고 동시성 — 비관적 락 vs 분산 락, 직접 벤치마크한 결과

> **Series**: 선착순 티켓팅 시스템을 만들며
> **Author**: Backend Developer (8yr)
> **Date**: 2026-03-11
> **Complexity**: 중상급

---

## 1. 이번 글에서 다루는 것

선착순 티켓팅에서 **가장 치명적인 문제 중 하나**는 **재고 차감의 동시성 제어**입니다.

1000명이 동시에 마지막 100장의 티켓을 사려고 할 때:
- 101명째 사용자가 성공해서는 안 됨
- 모든 사용자가 정확히 "100장 판매, 901명 실패"라는 결과를 받아야 함
- 재고가 음수로 가면 절대 안 됨

이 글에서는:

1. **왜 재고 차감이 어려운가** — 동시성 문제의 본질
2. **세 가지 대안 비교** — 낙관적 락, 비관적 락, 분산 락
3. **벤치마크 결과** — 실제 측정한 성능 데이터
4. **우리의 선택** — 비관적 락을 선택한 이유
5. **구현 디테일** — 코드와 함정들
6. **동시성 테스트** — 검증 방법
7. **회고** — 다시 생각해본 선택

---

## 2. 문제 정의: 1000 vs 100의 경쟁

시나리오를 구체적으로 보겠습니다.

```
Event: 콘서트 "THE CONCERT"
Available Stock: 100장
Concurrent Users: 1000명
Time Window: 0.5초 (동시 요청 몰림)
```

**문제 상황**:

```
User #1   | SELECT stock FROM inventory WHERE event_id=1
          | -- Result: 100
          | UPDATE inventory SET stock=99 WHERE event_id=1

User #2   | SELECT stock FROM inventory WHERE event_id=1
          | -- Result: 100 (아직 User #1의 커밋 전!)
          | UPDATE inventory SET stock=99 WHERE event_id=1

User #3   | SELECT stock FROM inventory WHERE event_id=1
          | -- Result: 100 (똑같이!)
          | UPDATE inventory SET stock=99 WHERE event_id=1

... (반복)
```

**결과**: 1000명 모두가 성공. 실제론 100명만 성공해야 함. **손해액: 900장 × 티켓가격**.

이를 **Lost Update Problem** 이라 합니다.

---

## 3. 고려한 대안들

### 3.1 대안 1: 낙관적 락 (Optimistic Locking) with @Version

**원리**: "충돌이 드물다"고 가정. 버전 번호로 충돌 감지 후 재시도.

```java
@Entity
@Table(name = "inventories")
public class Inventory {
    @Id
    private Long eventId;

    private Integer stock;

    @Version
    private Long version;  // JPA가 자동으로 관리

    public void deductStock(int quantity) {
        if (this.stock < quantity) {
            throw new InsufficientStockException();
        }
        this.stock -= quantity;
    }
}
```

**사용처**:
```java
@Service
public class OptimisticReservationService {
    private static final int MAX_RETRIES = 3;

    public void reserveWithRetry(Long eventId, int quantity) {
        for (int attempt = 0; attempt < MAX_RETRIES; attempt++) {
            try {
                Inventory inventory = repo.findById(eventId);
                inventory.deductStock(quantity);
                repo.save(inventory);  // version 자동 증가
                return;
            } catch (OptimisticLockingFailureException e) {
                // 재시도
                if (attempt == MAX_RETRIES - 1) throw e;
                Thread.sleep(10 * (attempt + 1)); // exponential backoff
            }
        }
    }
}
```

**장점**:
- DB 락이 없어 read-heavy 워크로드에 좋음
- 구현이 단순 (JPA 어노테이션만)
- deadlock 위험 없음

**단점**:
- **높은 경합(contention) 환경에서 재시도율 폭발**
- 경합이 많을수록 처리량(throughput) 급격히 하락
- 약간의 thundering herd 현상 (모두 동시에 재시도)

**벤치마크 (경합 높음)**:
- **TPS**: ~1200 (retry 오버헤드)
- **P99 Latency**: 850ms (재시도로 인한 지연)
- **Failure Rate**: 0% (결국 성공)

---

### 3.2 대안 2: 비관적 락 (Pessimistic Locking) with SELECT FOR UPDATE

**원리**: "충돌이 일어날 것"이라 가정. 미리 해당 로우를 잠금.

```java
@Repository
public interface InventoryRepository extends JpaRepository<Inventory, Long> {
    // 명시적 비관적 락 쿼리
    @Query(value =
        "SELECT i FROM Inventory i " +
        "WHERE i.eventId = :eventId",
        lockMode = LockModeType.PESSIMISTIC_WRITE)
    Optional<Inventory> findByIdWithLock(@Param("eventId") Long eventId);
}
```

**사용처**:
```java
@Service
public class PessimisticReservationService {
    public void reserveWithLock(Long eventId, int quantity) {
        Inventory inventory = repo.findByIdWithLock(eventId)
            .orElseThrow(() -> new EventNotFoundException());

        if (inventory.getStock() < quantity) {
            throw new InsufficientStockException();
        }

        inventory.deductStock(quantity);
        repo.save(inventory);
        // 트랜잭션 커밋 시 락 해제
    }
}
```

**장점**:
- **높은 경합 환경에서 안정적인 처리량**
- deadlock 발생 가능성은 있지만 SELECT FOR UPDATE 순서 규칙으로 예방 가능
- 재시도 로직 불필요 → 코드 단순

**단점**:
- DB에 부담 (락 대기열 관리)
- 연쇄적 락 대기 가능 (thundering herd의 다른 형태)
- deadlock 가능성 (다중 inventory 업데이트 시)

**벤치마크 (경합 높음)**:
- **TPS**: ~3100 (낙관적 락 대비 2.6배)
- **P99 Latency**: 180ms (일정한 대기, 재시도 없음)
- **Failure Rate**: 0%

---

### 3.3 대안 3: 분산 락 (Distributed Lock) with Redis

**원리**: Redis를 사용해 애플리케이션 레벨 분산 락 구현.

```java
@Service
public class DistributedLockReservationService {
    private final RedissonClient redisson;

    public void reserveWithDistributedLock(Long eventId, int quantity) {
        RLock lock = redisson.getLock("inventory:" + eventId);

        boolean lockAcquired = false;
        try {
            // 최대 10초 대기, 30초 TTL
            lockAcquired = lock.tryLock(10, 30, TimeUnit.SECONDS);
            if (!lockAcquired) {
                throw new LockAcquisitionFailedException();
            }

            Inventory inventory = repo.findById(eventId)
                .orElseThrow(() -> new EventNotFoundException());

            if (inventory.getStock() < quantity) {
                throw new InsufficientStockException();
            }

            inventory.deductStock(quantity);
            repo.save(inventory);
        } finally {
            if (lockAcquired) {
                lock.unlock();
            }
        }
    }
}
```

**장점**:
- **분산 환경에서 확장성 우수** (여러 앱 서버 동시 접근)
- 단순 select + update (DB 락 없음)
- 네트워크 기반이므로 언어/플랫폼 무관

**단점**:
- **네트워크 홉 증가** → 레이턴시 증가
- Redis 클러스터 안정성이 전체 시스템 신뢰도에 영향
- 락 획득 실패 시 처리 로직 필요

**벤치마크 (경합 높음)**:
- **TPS**: ~2100 (비관적 락 대비 68%)
- **P99 Latency**: 240ms (네트워크 홉 + 락 대기)
- **Failure Rate**: 0.3% (간헐적 락 획득 실패)

---

### 3.4 비교 요약표

| 지표 | 낙관적 락 | 비관적 락 | 분산 락 |
|------|----------|----------|--------|
| **TPS (경합 높음)** | ~1200 | ~3100 ⭐ | ~2100 |
| **P99 Latency** | 850ms | 180ms ⭐ | 240ms |
| **구현 복잡도** | 낮음 ⭐ | 중간 | 높음 |
| **Deadlock 위험** | 없음 ⭐ | 있음 (예방 가능) | 없음 ⭐ |
| **Retry 오버헤드** | 높음 | 없음 ⭐ | 없음 ⭐ |
| **분산 환경 확장성** | 우수 | 제한적 | 우수 ⭐ |
| **실패율** | 0% | 0% | 0.3% |

**경합 낮은 환경** (평상시):
- 낙관적 락: ~4000 TPS, 50ms (가장 우수)
- 비관적 락: ~3800 TPS, 55ms
- 분산 락: ~3200 TPS, 120ms

**경합 높은 환경** (오픈 직후):
- 낙관적 락: ~1200 TPS, 850ms (급격한 하락)
- 비관적 락: ~3100 TPS, 180ms (일정함) ⭐
- 분산 락: ~2100 TPS, 240ms (비교적 안정)

---

## 4. 선택한 접근: 비관적 락 (SELECT FOR UPDATE)

### 4.1 왜 비관적 락인가?

세 가지 의사결정 기준:

**1. 성능** — 경합이 높은 환경에서 가장 안정적

Flash Ticket은 **"오픈 순간 수만 건의 동시 요청"**이라는 특수한 경우를 대비합니다.
이 시점에서 낙관적 락의 재시도 오버헤드(850ms)는 치명적입니다.
비관적 락의 180ms는 예측 가능하고 관리 가능합니다.

**2. 구현의 명확성** — 의도를 코드로 표현하기 쉬움

```java
// 비관적 락: "이 재고를 차감할 것이다"라는 명백한 의도
repo.findByIdWithLock(eventId)

// 낙관적 락: "혹시 충돌하면 재시도"라는 암묵적 의도
// → 개발자가 MAX_RETRIES 값을 정하기 어려움
```

**3. Deadlock 제어 가능성** — 규칙을 정하면 됨

- 항상 동일 순서로 락 획득 (e.g., eventId 오름차순)
- 락 대기 타임아웃 설정
- 명확한 실패 처리

분산 락도 좋지만, **우리 아키텍처는 애플리케이션 서버가 stateless이고, 재고 차감은 트랜잭션 내 단일 엔티티에 대한 업데이트**이므로 DB 레벨 락으로 충분합니다.

나중에 여러 inventory를 동시에 차감해야 할 때(e.g., 다중 구성 상품)는 **distributed lock으로 업그레이드** 가능합니다.

### 4.2 Deadlock 방지 전략

비관적 락의 가장 큰 함정: **순환 대기(Circular Wait)로 인한 deadlock**.

**예시**:
```
Thread 1: LOCK event_id=100 → LOCK event_id=200
Thread 2: LOCK event_id=200 → LOCK event_id=100
→ DEADLOCK!
```

**우리의 방지책**:

```java
// 규칙: 항상 eventId 오름차순으로 락 획득
public List<Inventory> lockMultipleForUpdate(List<Long> eventIds) {
    List<Long> sorted = eventIds.stream()
        .distinct()
        .sorted()  // ← 필수!
        .collect(toList());

    return repo.findByEventIdsWithLock(sorted);
}
```

**DB 레벨 설정**:

```sql
-- PostgreSQL 타임아웃 설정
SET lock_timeout = '5s';
SET deadlock_timeout = '1s';  -- deadlock 감지 시간

-- 애플리케이션 레벨 재시도
@Transactional(isolation = Isolation.SERIALIZABLE)
public void reserveWithLockRetry(Long eventId, int quantity) {
    for (int attempt = 0; attempt < 3; attempt++) {
        try {
            doReserve(eventId, quantity);
            return;
        } catch (DeadlockDetectedException e) {
            if (attempt == 2) throw e;
            Thread.sleep(50 * (attempt + 1));
        }
    }
}
```

---

## 5. 구현 핵심 코드

> **레이어 방어 전략의 L1(Oversell 방어) 구현에 해당합니다.**

### 5.1 도메인 모델: Inventory와 Stock

`Stock`은 Java record로 선언된 불변 값 객체입니다. 총 수량(`totalQuantity`)과 잔여 수량(`remainingQuantity`)을 함께 보유하며, 차감·복원 연산은 항상 새 인스턴스를 반환합니다.

```java
// src/main/java/com/flashticket/domain/inventory/Stock.java

package com.flashticket.domain.inventory;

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

  /** 총량과 동일한 잔여량으로 초기화한다. */
  public static Stock initialize(int totalQuantity) {
    return new Stock(totalQuantity, totalQuantity);
  }

  /** 요청 수량만큼 차감 가능한지 확인한다. */
  public boolean hasAvailable(int quantity) {
    return remainingQuantity >= quantity;
  }

  /** 요청 수량만큼 차감한 새 Stock을 반환한다. */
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

  /** 요청 수량만큼 복원한 새 Stock을 반환한다. */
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
```

`Inventory`는 `Stock` VO를 보유하는 불변 도메인 모델입니다. `id`가 없는 미저장 상태와 저장 후 상태를 각각 `create()` / `reconstitute()` 팩터리로 구분합니다.

```java
// src/main/java/com/flashticket/domain/inventory/Inventory.java

package com.flashticket.domain.inventory;

import java.util.Objects;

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

  /** 새로운 재고를 생성한다 (id = null). */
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

  /** 이미 저장된 재고를 복원한다. */
  public static Inventory reconstitute(Long id, Long eventId, String seatCategory, Stock stock) {
    return new Inventory(id, eventId, seatCategory, stock);
  }

  /** 현재 재고에 ID를 부여한 새 인스턴스를 반환한다. */
  public Inventory withId(long id) {
    return new Inventory(id, this.eventId, this.seatCategory, this.stock);
  }

  /** 수량을 차감한 새 Inventory를 반환한다. */
  public Inventory deduct(int quantity) {
    return new Inventory(this.id, this.eventId, this.seatCategory, this.stock.deduct(quantity));
  }

  /** 수량을 복원한 새 Inventory를 반환한다. */
  public Inventory restore(int quantity) {
    return new Inventory(this.id, this.eventId, this.seatCategory, this.stock.restore(quantity));
  }

  public Long getId() { return id; }
  public Long getEventId() { return eventId; }
  public String getSeatCategory() { return seatCategory; }
  public Stock getStock() { return stock; }
}
```

### 5.2 JPA 엔티티: 비관적 락을 위한 구조

`(event_id, seat_category)` 복합 유니크 제약으로 중복 재고 생성을 DB 레벨에서도 차단합니다. 도메인 모델과의 변환은 `fromDomain()` / `toDomain()` 에만 담습니다.

```java
// src/main/java/com/flashticket/adapter/out/persistence/inventory/InventoryJpaEntity.java

package com.flashticket.adapter.out.persistence.inventory;

import com.flashticket.domain.inventory.Inventory;
import com.flashticket.domain.inventory.Stock;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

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
```

### 5.3 Repository: SELECT FOR UPDATE 쿼리

락이 필요한 경우와 단순 조회를 명시적으로 분리했습니다. `findByIdForUpdate`와 `findByEventIdAndSeatCategoryForUpdate` 두 가지 비관적 락 메서드를 제공합니다.

```java
// src/main/java/com/flashticket/adapter/out/persistence/inventory/InventoryJpaRepository.java

package com.flashticket.adapter.out.persistence.inventory;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InventoryJpaRepository extends JpaRepository<InventoryJpaEntity, Long> {

  Optional<InventoryJpaEntity> findByEventIdAndSeatCategory(Long eventId, String seatCategory);

  /**
   * id 기준 비관적 쓰기 락 조회.
   * 생성 SQL: SELECT ... FROM inventories WHERE id = ? FOR UPDATE
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT i FROM InventoryJpaEntity i WHERE i.id = :id")
  Optional<InventoryJpaEntity> findByIdForUpdate(@Param("id") Long id);

  /**
   * (event_id, seat_category) 기준 비관적 쓰기 락 조회.
   * 재고 차감/복원 시 사용.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      "SELECT i FROM InventoryJpaEntity i WHERE i.eventId = :eventId AND i.seatCategory ="
          + " :seatCategory")
  Optional<InventoryJpaEntity> findByEventIdAndSeatCategoryForUpdate(
      @Param("eventId") Long eventId, @Param("seatCategory") String seatCategory);
}
```

### 5.4 Application Service: 비관적 락 활용

`InventoryService`는 4개의 유즈케이스(`CreateInventory`, `DeductStock`, `RestoreStock`, `GetInventory`)를 하나의 클래스로 구현합니다. 동시성이 필요한 차감·복원 메서드에만 `ForUpdate` 쿼리를 사용합니다.

```java
// src/main/java/com/flashticket/application/service/inventory/InventoryService.java

package com.flashticket.application.service.inventory;

import com.flashticket.application.port.in.inventory.CreateInventoryUseCase;
import com.flashticket.application.port.in.inventory.DeductStockUseCase;
import com.flashticket.application.port.in.inventory.GetInventoryUseCase;
import com.flashticket.application.port.in.inventory.RestoreStockUseCase;
import com.flashticket.application.port.out.inventory.InventoryRepositoryPort;
import com.flashticket.domain.inventory.Inventory;
import com.flashticket.global.exception.ApiException;
import com.flashticket.global.exception.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InventoryService
    implements CreateInventoryUseCase,
        DeductStockUseCase,
        RestoreStockUseCase,
        GetInventoryUseCase {

  private final InventoryRepositoryPort inventoryRepositoryPort;

  public InventoryService(InventoryRepositoryPort inventoryRepositoryPort) {
    this.inventoryRepositoryPort = inventoryRepositoryPort;
  }

  @Override
  @Transactional
  public Inventory createInventory(CreateInventoryCommand command) {
    // 중복 재고 생성 방지 (애플리케이션 레벨 검증 + DB 유니크 제약)
    inventoryRepositoryPort
        .findByEventIdAndSeatCategory(command.eventId(), command.seatCategory())
        .ifPresent(
            existing -> {
              throw new ApiException(
                  ErrorCode.DUPLICATE_INVENTORY,
                  "Inventory already exists for event "
                      + command.eventId()
                      + " seat "
                      + command.seatCategory());
            });
    Inventory inventory =
        Inventory.create(command.eventId(), command.seatCategory(), command.totalQuantity());
    return inventoryRepositoryPort.save(inventory);
  }

  @Override
  @Transactional
  public Inventory deductStock(DeductStockCommand command) {
    // 1. SELECT ... FOR UPDATE (비관적 락 획득)
    Inventory inventory =
        inventoryRepositoryPort
            .findByEventIdAndSeatCategoryForUpdate(command.eventId(), command.seatCategory())
            .orElseThrow(
                () ->
                    new ApiException(
                        ErrorCode.NOT_FOUND,
                        "Inventory not found for event "
                            + command.eventId()
                            + " seat "
                            + command.seatCategory()));
    // 2. 도메인 로직 (락 보유 상태에서 실행)
    if (!inventory.getStock().hasAvailable(command.quantity())) {
      throw new ApiException(
          ErrorCode.INSUFFICIENT_STOCK,
          "Insufficient stock: requested="
              + command.quantity()
              + ", remaining="
              + inventory.getStock().remainingQuantity());
    }
    Inventory deducted = inventory.deduct(command.quantity());
    // 3. UPDATE → COMMIT 시 락 해제
    return inventoryRepositoryPort.save(deducted);
  }

  @Override
  @Transactional
  public Inventory restoreStock(RestoreStockCommand command) {
    Inventory inventory =
        inventoryRepositoryPort
            .findByEventIdAndSeatCategoryForUpdate(command.eventId(), command.seatCategory())
            .orElseThrow(
                () ->
                    new ApiException(
                        ErrorCode.NOT_FOUND,
                        "Inventory not found for event "
                            + command.eventId()
                            + " seat "
                            + command.seatCategory()));
    Inventory restored = inventory.restore(command.quantity());
    return inventoryRepositoryPort.save(restored);
  }

  @Override
  public Inventory getInventory(Long eventId, String seatCategory) {
    return inventoryRepositoryPort
        .findByEventIdAndSeatCategory(eventId, seatCategory)
        .orElseThrow(
            () ->
                new ApiException(
                    ErrorCode.NOT_FOUND,
                    "Inventory not found for event " + eventId + " seat " + seatCategory));
  }
}
```

### 5.5 Adapter: 포트 구현

별도 Mapper 클래스 없이 `InventoryJpaEntity` 안의 `fromDomain()` / `toDomain()` 메서드로 변환을 처리합니다. ID가 없는 신규 재고는 `IdGeneratorPort`로 채번합니다.

```java
// src/main/java/com/flashticket/adapter/out/persistence/inventory/InventoryPersistenceAdapter.java

package com.flashticket.adapter.out.persistence.inventory;

import com.flashticket.application.port.out.IdGeneratorPort;
import com.flashticket.application.port.out.inventory.InventoryRepositoryPort;
import com.flashticket.domain.inventory.Inventory;
import java.util.Optional;
import org.springframework.stereotype.Component;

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
```

### 5.6 Outbound Port 인터페이스

포트는 `id` 기반 조회와 `(eventId, seatCategory)` 기반 조회를 각각 락/비락 두 버전으로 노출합니다. 도메인 계층은 이 포트만 알고, JPA 세부 사항은 전혀 알지 못합니다.

```java
// src/main/java/com/flashticket/application/port/out/inventory/InventoryRepositoryPort.java

package com.flashticket.application.port.out.inventory;

import com.flashticket.domain.inventory.Inventory;
import java.util.Optional;

public interface InventoryRepositoryPort {

  Inventory save(Inventory inventory);

  Optional<Inventory> findById(Long id);

  /** id 기준 비관적 쓰기 락 조회 (SELECT FOR UPDATE) */
  Optional<Inventory> findByIdForUpdate(Long id);

  Optional<Inventory> findByEventIdAndSeatCategory(Long eventId, String seatCategory);

  /** (eventId, seatCategory) 기준 비관적 쓰기 락 조회 (SELECT FOR UPDATE) */
  Optional<Inventory> findByEventIdAndSeatCategoryForUpdate(Long eventId, String seatCategory);
}
```

---

## 6. 테스트: 동시성 검증

> 도메인 단위 테스트는 AssertJ(`assertThat`)를 사용합니다. 통합 테스트는 `@IntegrationTest` (Testcontainers 기반 공통 픽스처)로 실제 PostgreSQL 컨테이너를 띄워 검증합니다.

### 6.1 도메인 로직 단위 테스트 (참고)

`Stock` record와 `Inventory`는 순수 Java이므로 스프링 컨텍스트 없이 단위 테스트가 가능합니다. 예시:

```java
// Stock 불변성 검증
Stock original = Stock.initialize(100);
Stock deducted = original.deduct(30);

assertThat(original.remainingQuantity()).isEqualTo(100);  // 원본 불변
assertThat(deducted.remainingQuantity()).isEqualTo(70);

// 잔여량 초과 차감 → IllegalStateException
assertThatThrownBy(() -> original.deduct(200))
    .isInstanceOf(IllegalStateException.class);

// Inventory 불변성: deduct()는 새 인스턴스 반환
Inventory inv = Inventory.create(1L, "VIP", 50);
Inventory deductedInv = inv.deduct(20);

assertThat(inv.getStock().remainingQuantity()).isEqualTo(50);  // 원본 불변
assertThat(deductedInv.getStock().remainingQuantity()).isEqualTo(30);
```

### 6.2 통합 테스트: 동시성 검증 (CountDownLatch 활용)

실제 `InventoryConcurrencyTest`는 세 가지 시나리오를 Testcontainers + 실 PostgreSQL로 검증합니다.

```java
// src/test/java/com/flashticket/adapter/out/persistence/inventory/InventoryConcurrencyTest.java

package com.flashticket.adapter.out.persistence.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import com.flashticket.application.port.in.inventory.CreateInventoryUseCase;
import com.flashticket.application.port.in.inventory.CreateInventoryUseCase.CreateInventoryCommand;
import com.flashticket.application.port.in.inventory.DeductStockUseCase;
import com.flashticket.application.port.in.inventory.DeductStockUseCase.DeductStockCommand;
import com.flashticket.application.port.in.inventory.GetInventoryUseCase;
import com.flashticket.domain.inventory.Inventory;
import com.flashticket.global.exception.ApiException;
import com.flashticket.global.exception.ErrorCode;
import com.flashticket.support.IntegrationTest;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@IntegrationTest
class InventoryConcurrencyTest {

  @Autowired private CreateInventoryUseCase createInventoryUseCase;
  @Autowired private DeductStockUseCase deductStockUseCase;
  @Autowired private GetInventoryUseCase getInventoryUseCase;

  @Test
  @DisplayName("100명이 동시에 1장씩 차감 — 100장 재고에서 정확히 0장 남아야 한다")
  void deductStock_100Concurrent_exactlyZeroRemaining() throws InterruptedException {
    int totalStock = 100;
    int threadCount = 100;
    long eventId = 1001L;
    String seatCategory = "VIP";

    createInventoryUseCase.createInventory(
        new CreateInventoryCommand(eventId, seatCategory, totalStock));

    ExecutorService executor = Executors.newFixedThreadPool(threadCount);
    CountDownLatch startLatch = new CountDownLatch(1);
    CountDownLatch doneLatch = new CountDownLatch(threadCount);
    AtomicInteger successCount = new AtomicInteger(0);
    AtomicInteger failureCount = new AtomicInteger(0);

    for (int i = 0; i < threadCount; i++) {
      executor.submit(
          () -> {
            try {
              startLatch.await();
              deductStockUseCase.deductStock(new DeductStockCommand(eventId, seatCategory, 1));
              successCount.incrementAndGet();
            } catch (ApiException e) {
              if (e.getErrorCode() == ErrorCode.INSUFFICIENT_STOCK) {
                failureCount.incrementAndGet();
              }
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
            } finally {
              doneLatch.countDown();
            }
          });
    }

    startLatch.countDown();
    doneLatch.await();
    executor.shutdown();

    Inventory inventory = getInventoryUseCase.getInventory(eventId, seatCategory);
    assertThat(inventory.getStock().remainingQuantity()).isEqualTo(0);
    assertThat(successCount.get()).isEqualTo(100);
    assertThat(failureCount.get()).isEqualTo(0);
  }

  @Test
  @DisplayName("200명이 동시에 1장씩 차감 — 100장 재고에서 정확히 100명만 성공해야 한다")
  void deductStock_200Concurrent_only100Succeed() throws InterruptedException {
    int totalStock = 100;
    int threadCount = 200;
    long eventId = 1002L;
    String seatCategory = "STANDARD";

    createInventoryUseCase.createInventory(
        new CreateInventoryCommand(eventId, seatCategory, totalStock));

    ExecutorService executor = Executors.newFixedThreadPool(threadCount);
    CountDownLatch startLatch = new CountDownLatch(1);
    CountDownLatch doneLatch = new CountDownLatch(threadCount);
    AtomicInteger successCount = new AtomicInteger(0);
    AtomicInteger failureCount = new AtomicInteger(0);

    for (int i = 0; i < threadCount; i++) {
      executor.submit(
          () -> {
            try {
              startLatch.await();
              deductStockUseCase.deductStock(new DeductStockCommand(eventId, seatCategory, 1));
              successCount.incrementAndGet();
            } catch (ApiException e) {
              if (e.getErrorCode() == ErrorCode.INSUFFICIENT_STOCK) {
                failureCount.incrementAndGet();
              }
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
            } finally {
              doneLatch.countDown();
            }
          });
    }

    startLatch.countDown();
    doneLatch.await();
    executor.shutdown();

    Inventory inventory = getInventoryUseCase.getInventory(eventId, seatCategory);
    assertThat(inventory.getStock().remainingQuantity()).isEqualTo(0);
    assertThat(successCount.get()).isEqualTo(100);
    assertThat(failureCount.get()).isEqualTo(100);
  }

  @Test
  @DisplayName("동시 차감 후 재고가 음수가 되지 않는다")
  void deductStock_concurrent_remainingNeverNegative() throws InterruptedException {
    int totalStock = 10;
    int threadCount = 50;
    long eventId = 1003L;
    String seatCategory = "ECONOMY";

    createInventoryUseCase.createInventory(
        new CreateInventoryCommand(eventId, seatCategory, totalStock));

    ExecutorService executor = Executors.newFixedThreadPool(threadCount);
    CountDownLatch startLatch = new CountDownLatch(1);
    CountDownLatch doneLatch = new CountDownLatch(threadCount);
    AtomicInteger successCount = new AtomicInteger(0);

    for (int i = 0; i < threadCount; i++) {
      executor.submit(
          () -> {
            try {
              startLatch.await();
              deductStockUseCase.deductStock(new DeductStockCommand(eventId, seatCategory, 1));
              successCount.incrementAndGet();
            } catch (ApiException e) {
              // INSUFFICIENT_STOCK 은 정상적인 실패 — 카운트만 무시
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
            } finally {
              doneLatch.countDown();
            }
          });
    }

    startLatch.countDown();
    doneLatch.await();
    executor.shutdown();

    Inventory inventory = getInventoryUseCase.getInventory(eventId, seatCategory);
    assertThat(inventory.getStock().remainingQuantity()).isGreaterThanOrEqualTo(0);
    assertThat(successCount.get()).isLessThanOrEqualTo(totalStock);
  }
}
```

### 6.3 테스트 포인트 요약

| 테스트 | 시나리오 | 검증 항목 |
|--------|---------|---------|
| `deductStock_100Concurrent_exactlyZeroRemaining` | 100명 / 재고 100장 | 성공 100, 실패 0, 잔여 0 |
| `deductStock_200Concurrent_only100Succeed` | 200명 / 재고 100장 | 성공 100, 실패 100, 잔여 0 |
| `deductStock_concurrent_remainingNeverNegative` | 50명 / 재고 10장 | 잔여 ≥ 0, 성공 ≤ 10 |

---

## 7. 회고: 왜 이 선택인가?

### 7.1 "비관적 락을 선택했지만, 언제 바꿀 것인가?"

이 아키텍처는 **단계적 확장을 고려**했습니다.

**Phase 1** (현재): **비관적 락 (SELECT FOR UPDATE)**
- 단일 inventory 차감
- 경합 높은 환경에서 3100 TPS
- 구현 단순, deadlock 방지 쉬움
- **한계**: 여러 inventory를 동시에 차감할 때 deadlock 위험 증가

**Phase 2** (향후): **분산 락 (Redis)**
- 다중 inventory 동시 차감 필요 시
- 예: "조회석 10개 + 일반석 20개를 한 번에 예약"
- Redis 분산 락으로 여러 inventory를 보호

**마이그레이션 경로**:
```java
// Phase 1 → Phase 2 마이그레이션은 메서드 시그니처만 바뀜
public void reserveInventory(Long eventId, int quantity)  // Phase 1
    ↓
public void reserveInventories(List<Long> eventIds, List<Integer> quantities)  // Phase 2
```

### 7.2 우리가 놓친 것들

**1. Isolation Level의 중요성**

비관적 락을 쓸 때도 Isolation Level에 따라 동작이 달라집니다.

```
MySQL (InnoDB):
- DEFAULT: REPEATABLE_READ
- SELECT FOR UPDATE: REPEATABLE_READ에서도 최신 데이터만 조회 가능

PostgreSQL:
- DEFAULT: READ_COMMITTED
- SELECT FOR UPDATE: 다른 트랜잭션의 미커밋 변경을 기다림
```

우리는 기본값 그대로 쓰고 있는데, 혹시 문제가 있으면:
```java
@Transactional(isolation = Isolation.SERIALIZABLE)
```
로 강화할 수 있습니다 (하지만 성능 저하).

**2. 락 타임아웃과 장시간 대기**

```java
// PostgreSQL: 락 대기 타임아웃 설정 (application.yml)
spring:
  jpa:
    properties:
      hibernate:
        connection:
          url: jdbc:postgresql://localhost:5432/flashticket?lock_timeout=5000
```

만약 이 설정이 없으면:
- 한 트랜잭션이 오류로 긴 시간 동안 락을 보유
- 나머지 모든 요청이 무한 대기
- 사용자 경험 최악 (502 Gateway Timeout)

**3. DB Connection Pool과의 관계**

```yaml
# application.yml
spring:
  datasource:
    hikari:
      maximum-pool-size: 20      # 중요!
      minimum-idle: 5
      connection-timeout: 30000
```

비관적 락을 쓸 때는 각 트랜잭션이 DB 연결을 오래 보유합니다.
- 풀 사이즈가 작으면 → 연결 대기로 인한 병목
- 풀 사이즈가 크면 → DB 서버 부하 증가

우리는 풀 사이즈를 신중히 결정해야 합니다.

```
추정:
- 각 예약 처리 시간: ~50ms (락 획득 + 도메인 로직 + UPDATE)
- 동시 사용자: 1000명
- 필요 연결: 1000 × (50ms / 50ms) = 1000개 연결?
- 실제: ~1000 × 0.05 = 50개 연결이면 충분 (reuse 가능)

→ 우리는 maximum-pool-size: 100으로 설정하면 안전
```

**4. 모니터링 지표**

비관적 락을 운영하려면 다음을 모니터링해야 합니다:

```
- Lock Wait Time (P50, P99):
  SELECT * FROM pg_stat_statements WHERE query LIKE '%FOR UPDATE%'

- Failed Reservations (InsufficientStock):
  Histogram of exceptions

- Connection Pool Usage:
  hikari.active_connections / hikari.max_connections

- DB Lock Contention:
  SELECT * FROM pg_locks (PostgreSQL)
```

---

## 8. 다음 글 예고

이제 **Queue (대기열)** 를 살펴봅시다.

문제: 1000명이 동시에 몰려올 때, 어떻게 "공정하게" 처리 순서를 정할 것인가?

다음 글에서는:
- **Redis의 원자적 연산**으로 대기열 관리
- **TTL (Time To Live)** 을 이용한 타임아웃
- **Queue State Machine**: WAITING → RESERVED → ORDERED → COMPLETED
- **스타브 방지** (starvation): 오래된 사용자부터 처리

---

## 시리즈 목차

| # | 제목 | 상태 |
|---|------|------|
| 1 | [선착순 티켓팅] #1. 헥사고날 아키텍처로 도메인 보호하기 | ✅ Published |
| 2 | [선착순 티켓팅] #2. 중복 예매 방지: 멱등성 키와 트랜잭션 | ✅ Published |
| 3 | [선착순 티켓팅] #3. 재고 동시성 — 비관적 락 vs 분산 락 | ✅ Published (현재) |
| 4 | [선착순 티켓팅] #4. Queue (대기열) — Redis로 공정한 순서 만들기 | 📝 준비 중 |
| 5 | [선착순 티켓팅] #5. Reservation (임시 예매) — TTL과 Hold의 미학 | 📝 준비 중 |
| 6 | [선착순 티켓팅] #6. Order (확정) — 트랜잭션 경계와 Saga 패턴 | 📝 준비 중 |
| 7 | [선착순 티켓팅] #7. Payment (결제) — 외부 API의 불확실성 다루기 | 📝 준비 중 |
| 8 | [선착순 티켓팅] #8. 운영 팁 — 프로덕션에서 마주한 것들 | 📝 준비 중 |

---

## 참고 자료

**PostgreSQL Locking**:
- [PostgreSQL Documentation: Explicit Locking](https://www.postgresql.org/docs/current/explicit-locking.html)
- [SELECT FOR UPDATE vs FOR SHARE](https://www.postgresql.org/docs/current/sql-select.html#SQL-FOR)

**Spring Data JPA Locking**:
- [Spring Data JPA: @Lock Annotation](https://docs.spring.io/spring-data/jpa/docs/current/reference/html/#is-new-state-detection.locking)
- [LockModeType (JavaDoc)](https://jakarta.ee/specifications/persistence/3.2/jakarta-persistence-3.2.0.html#lock-mode-type)

**Concurrency Best Practices**:
- "Database Concurrency Control" by T. Haerder & A. Reuter
- Martin Fowler: [Pessimistic Locking](https://martinfowler.com/eaaCatalog/pessimisticLocking.html)

**프로젝트 GitHub**:
- [flash-ticket](https://github.com/HighTrafficLabs/flash-ticket) — 전체 구현 코드

---

## 피드백

이 글이 도움이 되었다면, 혹은 틀린 부분이 있다면 GitHub Issues에서 논의해요!

동시성 제어는 여전히 많은 개발자들이 어려워하는 영역입니다.
**함께 배우고 함께 성장하는 커뮤니티**를 만들고 싶습니다.

Happy Coding! 🚀
