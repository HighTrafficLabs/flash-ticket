# Architecture Decision Records (ADR)

> 이 문서는 Flash Ticket 프로젝트에서 내린 주요 아키텍처 의사결정을 기록한다.
> 각 결정은 **컨텍스트 → 결정 → 이유 → 트레이드오프** 구조로 작성한다.

---

## ADR-001 · Application Service의 Spring 어노테이션 허용

**날짜:** 2026-03-22

**컨텍스트**
헥사고날 아키텍처 원칙상 Application Service는 프레임워크 의존성 없이 순수 Java여야 한다.
그러나 `@Transactional`, `@Service` 등 Spring 어노테이션을 쓰지 않으면 트랜잭션 관리를 직접 구현해야 한다.

**결정**
Application Service에서 `@Transactional`, `@Service` 사용을 허용한다.
Domain 레이어는 어떤 프레임워크 어노테이션도 허용하지 않는다.

**이유**
- `@Transactional`은 `jakarta.transaction` 스펙 기반으로, Spring은 구현체일 뿐이다.
- 실무에서 Spring 없는 Java 백엔드는 사실상 존재하지 않는다.
- 자체 트랜잭션 관리 구현 비용이 실익보다 크다.

**트레이드오프**
- Spring 외 프레임워크로 교체 시 Application Service도 수정 대상이 된다.
- Domain만 순수하게 유지되면 핵심 비즈니스 로직은 교체 영향을 받지 않는다.

---

## ADR-002 · 인바운드 포트에서 `Pageable` / `Page` 사용 허용

**날짜:** 2026-03-22

**컨텍스트**
`ListEventsUseCase` 등 목록 조회 인바운드 포트가 `org.springframework.data.domain.Page`,
`Pageable`을 반환/파라미터 타입으로 사용한다. 엄격한 헥사고날에서는 포트가 프레임워크 타입을
참조하면 안 된다. 자체 `PageRequest` / `PageResult` 타입을 정의하는 게 원칙이다.

**결정**
현재는 `Pageable` / `Page` 사용을 허용한다. 자체 타입으로의 전환은 보류한다.

**이유**
- `spring-data-commons`는 특정 저장소 기술(JPA, MongoDB 등)에 종속되지 않는 공통 추상화다.
- JPA → MongoDB / R2DBC 등 Spring Data 계열 간 전환 시에는 포트 변경이 불필요하다.
- 자체 타입 도입 시 컨트롤러·서비스 레이어에 변환 코드가 늘어 복잡도가 증가한다.

**트레이드오프**
- Spring Data를 완전히 제거하는 기술 교체(순수 JDBC, JOOQ 등) 시 포트 인터페이스도 수정 필요.
- 이 결정을 번복하려면 포트 + 서비스 + 컨트롤러 전 레이어를 수정해야 한다.

---

## ADR-003 · Inventory 동시성 제어 — 비관적 락 선택

**날짜:** 2026-03-22

**컨텍스트**
재고 차감은 동시 요청이 몰릴 때 oversell이 발생할 수 있다.
선택지는 두 가지였다: DB 비관적 락(`SELECT ... FOR UPDATE`) vs Redis 분산 락.

**결정**
DB 비관적 락을 사용한다. (`findByEventIdAndSeatCategoryForUpdate`)

**이유**
- 재고 차감은 DB 트랜잭션 내에서 원자적으로 처리되어야 한다.
- Redis 분산 락은 락 획득 후 DB 트랜잭션 실패 시 롤백과 락 해제를 별도로 관리해야 해 복잡도가 높다.
- L0(Queue)에서 트래픽을 1차로 조절하므로 비관적 락의 경합 빈도가 낮다.

**트레이드오프**
- DB 커넥션을 락 보유 시간 동안 점유한다.
- 극단적 트래픽에서는 커넥션 풀 고갈 위험이 있다. 이 경우 Redis DECR 원자 연산으로 전환을 검토한다.

---

## ADR-004 · Queue 스케줄러 단일 인스턴스 제약 — ShedLock 미도입

**날짜:** 2026-03-22

**컨텍스트**
`QueuePromotionScheduler`는 Redis `ZPOPMIN`으로 대기열 상위 N명을 꺼내 ELIGIBLE 처리한다.
분산 환경에서 여러 인스턴스가 동시에 실행되면 동일 사용자가 중복 처리될 수 있다.
ShedLock 등으로 단일 인스턴스 실행을 보장하는 것이 원칙이다.

**결정**
현재는 ShedLock을 도입하지 않는다. 단일 인스턴스 제약을 Javadoc으로만 명시한다.

**이유**
- 현재 단계에서는 단일 인스턴스 배포를 가정한다.
- ShedLock 도입은 DB 테이블 또는 Redis 기반 락 설정이 추가로 필요하다.
- `ZPOPMIN` 자체는 원자적이므로, 단일 인스턴스 환경에서는 안전하다.

**트레이드오프**
- 다중 인스턴스 배포 전환 시 반드시 ShedLock 또는 Lua 스크립트 기반 원자적 처리로 교체해야 한다.
- 이를 누락하면 동일 사용자가 중복으로 ELIGIBLE 처리되어 예매 중복이 발생할 수 있다.
