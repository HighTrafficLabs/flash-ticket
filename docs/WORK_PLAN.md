# Flash Ticket 작업 계획

> 각 세부 작업 = 1 PR 단위 (최소 단위, 독립 롤백 가능)

---

## Phase 1. 프로젝트 스켈레톤

프레임워크 설정과 헥사고날 패키지 구조를 잡는다. 이 단계가 끝나면 빈 껍데기지만 빌드·실행·테스트가 모두 돌아가는 상태.

| # | PR | 내용 | 비고 |
|---|-----|------|------|
| 1-1 | Spring Boot 프로젝트 초기화 | `build.gradle`, `application.yml`, Java 25 설정, Spotless 포맷터 | `./gradlew bootRun` 성공 |
| 1-2 | 헥사고날 패키지 구조 생성 | `domain/`, `application/port/{in,out}/`, `application/service/`, `adapter/{in/web,out/persistence,out/redis,out/messaging}/`, `global/` | 빈 패키지 + `package-info.java` |
| 1-3 | Docker Compose 인프라 구성 | PostgreSQL, Redis, Kafka + Zookeeper 컨테이너 정의 | `docker-compose up -d` 로 로컬 인프라 기동 |
| 1-4 | 글로벌 설정 및 예외 처리 | 공통 에러 응답 형식, `GlobalExceptionHandler`, 커스텀 예외 베이스 클래스 | `ErrorResponse(code, message, timestamp)` — 후속 PR: `ErrorCode`에 HTTP status 매핑 내재화, ArchUnit 도입으로 헥사고날 의존 방향 강제 |
| 1-5 | Testcontainers 기반 테스트 인프라 | PostgreSQL + Redis Testcontainer 베이스 클래스, 통합 테스트 프로파일 | `@IntegrationTest` 어노테이션 |

---

## 식별자(ID) 전략

- **계획**: 엔티티 식별자는 **Snowflake 계열** 애플리케이션 생성 ID 사용을 권장한다.
- **이유**: 분산·다중 노드 환경에서 DB IDENTITY만 쓰면 INSERT 직후 ID를 쓰려면 DB 왕복이 필요하고, 버스트 시 시퀀스/IDENTITY 부하가 걸릴 수 있다. Snowflake는 노드별로 시간순 유일 ID를 생성해 DB 부담을 줄이고, 저장 전에 식별자를 확정할 수 있다.
- **적용 시점**: Phase 2-2(Event 영속성) 또는 그 전에 Outbound Port `IdGenerator` + Snowflake 구현체를 두고, Event/Reservation/Order 등 주요 엔티티에 적용한다. 현재는 DB IDENTITY로 동작 중이며, Snowflake 도입 시 어댑터·엔티티 매핑만 교체하면 된다.

---

## 페이지네이션 전략

페이지네이션은 엔드포인트의 사용 맥락에 따라 두 가지 전략을 선택한다.

| 전략 | 설명 | 장점 | 단점 | 쿼리 예제 | 사용처 |
|------|------|------|------|---------|--------|
| **Offset 기반** (Spring Data `Page`/`Pageable`) | 페이지 번호로 시작점 지정. 총 건수·페이지 수 제공. | 임의 페이지 이동 가능, 사용자 친화적 | 대량 데이터에서 OFFSET 성능 저하 (예: 10만 번째 페이지 조회 시) | `GET /api/v1/events?page=0&size=20` | 관리자 대시보드, 데이터 변동이 적은 정적 목록 |
| **Cursor 기반** (Slice + lastId) | 마지막 조회 ID를 기준으로 다음 데이터 조회. 일정한 성능. | 대량 데이터에서도 성능 유지, 실시간 데이터 안정적 | 임의 페이지 이동 불가, 총 건수 모름 | `GET /api/v1/events?cursor=xxx&size=20` | 무한 스크롤, 사용자 피드, 고트래픽 엔드포인트 |

**현재 적용:**
- Event 목록 조회는 관리자 대시보드용 Offset 방식 적용.
- 향후 사용자향 피드 엔드포인트 추가 필요 시 Cursor 방식 도입 예정.

---

## Phase 2. Event 도메인

모든 도메인의 기반. 공연·경기 등 이벤트 CRUD와 캐싱.

| # | PR | 내용 | 비고 |
|---|-----|------|------|
| 2-1 | Event 도메인 모델 | `Event` 엔티티, `EventStatus` VO, 도메인 검증 로직 | 순수 Java, 프레임워크 의존 없음 |
| 2-2 | Event Outbound Port + JPA Adapter | `EventRepository` 포트 인터페이스 + JPA 구현체, DB 마이그레이션 | Flyway or DDL 스크립트 |
| 2-3 | Event Use Case + Application Service | `CreateEventUseCase`, `GetEventUseCase`, `ListEventsUseCase` 포트 + 구현체 | 페이지네이션 포함 |
| 2-4 | Event REST Controller | Inbound Adapter, Request/Response DTO, 입력 검증 | `POST/GET /api/v1/events` |
| 2-5 | Event 통합 테스트 | Testcontainers 기반 E2E 테스트 | 생성 → 조회 → 목록 흐름 |
| 2-6 | Event 캐싱 (Redis) | 이벤트 상세 조회 캐시, TTL 기반 만료, 캐시 무효화 | 핫 데이터 부하 분산 |

---

## Phase 3. Inventory 도메인 `L1: Oversell 방어`

이벤트에 종속된 좌석/티켓 재고. 동시성 제어가 핵심. Redis DECR 원자 연산으로 DB 락 없이 재고 초과 판매를 차단한다.

| # | PR | 내용 | 비고 |
|---|-----|------|------|
| 3-1 | Inventory 도메인 모델 | `Inventory` 엔티티, `Stock` VO, 차감/복원 도메인 로직 | 음수 재고 방지 검증 |
| 3-2 | Inventory Outbound Port + JPA Adapter | Repository 포트 + 구현체, 비관적 락 적용 | `SELECT ... FOR UPDATE` |
| 3-3 | Inventory Use Case + 동시성 제어 | `DeductStockUseCase`, `RestoreStockUseCase` + Redis 분산 락 or DB 락 선택 | 레이스 컨디션 방어 |
| 3-4 | Inventory REST Controller | 재고 조회·차감 API, 이벤트 연동 | `GET /api/v1/events/{id}/inventory` |
| 3-5 | Inventory 동시성 테스트 | 멀티스레드 재고 차감 경합 테스트 | `CountDownLatch` 기반 동시 요청 |

---

## Phase 4. Queue 도메인 `L0: Queue 방어`

오픈 시점 트래픽을 흡수하는 Redis 기반 대기열. 동시 처리량을 N명씩 조절하여 DB 부하를 예측 가능하게 만든다.

| # | PR | 내용 | 비고 |
|---|-----|------|------|
| 4-1 | Queue 도메인 모델 | `QueueEntry`, `QueuePosition`, 대기열 상태 정의 | 순수 도메인 로직 |
| 4-2 | Queue Redis Adapter | Sorted Set 기반 대기열 구현, 진입·이탈·순번 조회 | Lua 스크립트로 원자적 처리 (ADR-005) |
| 4-3 | Queue Use Case + 통과 제어 | `EnterQueueUseCase`, `CheckQueueUseCase`, 정원 안에서 최대 N명씩 통과시키는 스케줄러 | 동시 통과 인원 상한 (ADR-005) |
| 4-4 | Queue REST Controller + SSE/Polling | 대기열 진입 API, 순번 확인 (SSE or Polling) | `POST /api/v1/queue/enter` |
| 4-5 | Queue 통합 테스트 | 대기열 진입 → 순번 확인 → 통과 흐름 | Redis Testcontainer |

---

## Phase 5. Reservation 도메인 `L2: Duplicate 방어` `L3: Idempotency 방어`

대기열 통과 후 임시 예매 홀드. TTL 기반 자동 만료. DB Unique Constraint로 1인 1매를 보장하고, Redis SETNX 멱등키로 중복 요청을 흡수한다.

| # | PR | 내용 | 비고 |
|---|-----|------|------|
| 5-1 | Reservation 도메인 모델 | `Reservation`, `ReservationStatus` (HELD → CONFIRMED / EXPIRED), 상태 전이 규칙 | 도메인 이벤트 발행 |
| 5-2 | Reservation Outbound Port + Adapter | JPA 구현체 + Redis 임시 홀드 (TTL) | 홀드 만료 시 자동 해제 |
| 5-3 | 멱등성 메커니즘 | Redis 기반 멱등성 키, 중복 예매 요청 차단 | `SETNX` + TTL |
| 5-4 | Reservation Use Case | `CreateReservationUseCase` — 대기열 통과 확인 → 재고 차감 → 홀드 생성 | 트랜잭션 범위 최소화 |
| 5-5 | Reservation REST Controller | 예매 생성·조회·취소 API | `POST /api/v1/reservations` |
| 5-6 | Reservation 홀드 만료 처리 | 스케줄러 or Redis Keyspace Notification으로 만료 감지 → 재고 복원 | 자동 롤백 흐름 |
| 5-7 | Reservation 통합 테스트 | 홀드 생성 → 만료 → 재고 복원 E2E, 중복 요청 차단 테스트 | 시간 제어 필요 |

**대기열 연동 시 지킬 점** (ADR-005의 통과 상태를 쓰는 쪽)

- **자리 반납에 `leave`를 쓰지 않는다.** `leave`는 그 사이 다시 진입한 사용자의 대기 항목까지 지운다. `admitted`만 다루고, 저장된 만료 시각이 일치할 때만 지우는 전용 스크립트를 쓴다.
- **상태 조회가 통과 만료 시각을 돌려줘야 한다.** 위 반납 스크립트의 토큰이자, 화면의 남은 시간 표시에 쓴다.
- **통과 확인과 예매를 나누지 않는다.** 확인한 뒤 예매하기 전에 만료될 수 있다. 통과 상태를 검증하고 만료를 연장하는 원자적 연산 하나로 자리를 확보한다.
- **반납은 커밋 후에 한다.** 반납이 실패해도 판매를 롤백하지 않는다. 남은 자리는 만료로 정리된다.
- **예매할 때 이벤트 상태를 다시 확인한다.** 진입한 뒤에 판매가 중단됐을 수 있다.

---

## Phase 6. Order 도메인

예매 확정 후 주문 생성.

| # | PR | 내용 | 비고 |
|---|-----|------|------|
| 6-1 | Order 도메인 모델 | `Order`, `OrderStatus`, `OrderLine` | 예매 → 주문 전환 규칙 |
| 6-2 | Order Outbound Port + JPA Adapter | Repository 포트 + 구현체 | |
| 6-3 | Order Use Case | `ConfirmOrderUseCase` — 예매 확인 → 주문 생성 → 예매 상태 CONFIRMED | 중복 주문 방지 |
| 6-4 | Order REST Controller | 주문 생성·조회·내역 API | `POST /api/v1/orders` |
| 6-5 | Order 통합 테스트 | 예매 → 주문 전환 E2E, 중복 주문 시도 테스트 | |

---

## Phase 7. Payment 도메인

결제 처리 및 상태 관리.

| # | PR | 내용 | 비고 |
|---|-----|------|------|
| 7-1 | Payment 도메인 모델 | `Payment`, `PaymentStatus` 상태 머신 (PENDING → PAID / FAILED / REFUNDED) | 상태 전이 규칙 엄격 적용 |
| 7-2 | Payment Outbound Port + Adapter | PG 연동 포트 (외부 결제 게이트웨이 인터페이스) + Mock 구현체 | 실제 PG 없이 동작 |
| 7-3 | Payment Use Case | `ProcessPaymentUseCase`, `RefundPaymentUseCase` | 주문 상태 연동 |
| 7-4 | Payment REST Controller | 결제 요청·확인·환불 API | `POST /api/v1/payments` |
| 7-5 | Payment 상태 검증 테스트 | 결제 성공/실패/환불 시나리오, 잘못된 상태 전이 차단 | |

---

## Phase 8. Kafka 비동기 처리 `L4: Async 분리 방어`

비핵심 후처리를 이벤트 드리븐으로 분리. 알림/로그 등 후처리 장애가 메인 예매 플로우에 영향을 주지 않도록 격리한다.

| # | PR | 내용 | 비고 |
|---|-----|------|------|
| 8-1 | Kafka 설정 + Producer 기반 | Topic 정의, Producer 설정, 도메인 이벤트 → Kafka 메시지 변환 어댑터 | Outbound Adapter |
| 8-2 | 예매 완료 이벤트 발행 | 주문 확정 시 Kafka로 이벤트 발행 | 알림, 이력 적재 등 트리거 |
| 8-3 | Consumer 구현 | 알림 발송, 통계 적재 등 Consumer 구현 | 멱등 소비 보장 |
| 8-4 | Kafka 통합 테스트 | Testcontainers Kafka로 발행 → 소비 검증 | |

---

## Phase 9. 관측성 (Observability)

프로덕션 운영을 위한 모니터링·추적 인프라.

| # | PR | 내용 | 비고 |
|---|-----|------|------|
| 9-1 | Actuator + Health Check | Spring Actuator 활성화, DB/Redis/Kafka 커스텀 헬스 체크 | `/actuator/health` |
| 9-2 | 구조화된 로깅 | JSON 로깅 포맷, 요청 ID 전파 (MDC), 주요 흐름 로그 포인트 | 검색·필터 용이 |
| 9-3 | 메트릭 수집 | Micrometer + Prometheus 엔드포인트, 핵심 비즈니스 메트릭 (예매율, 재고 변동 등) | |
| 9-4 | 분산 추적 (선택) | Micrometer Tracing, 요청 흐름 시각화 | Zipkin or Jaeger |

---

## Phase 10. 성능 강화 및 안정성

버스트 트래픽 대응을 위한 마무리.

| # | PR | 내용 | 비고 |
|---|-----|------|------|
| 10-1 | Rate Limiting | API Gateway or 필터 레벨 요청 제한 | Redis 기반 슬라이딩 윈도우 |
| 10-2 | 부하 테스트 설정 | k6 or Gatling 스크립트, 티켓 오픈 시나리오 시뮬레이션 | 병목 식별 |
| 10-3 | 쿼리 최적화 + 인덱스 | 슬로우 쿼리 분석, 필요 인덱스 추가 | `EXPLAIN ANALYZE` 기반 |
| 10-4 | Circuit Breaker (선택) | 외부 PG 장애 시 빠른 실패, Resilience4j | Fallback 전략 |

---

## 레이어 방어 전략 (Layered Defense Strategy)

각 Phase가 담당하는 방어 레이어를 명시한다. 단일 레이어가 아닌 다층 방어로 정합성을 보장한다.

```
Request (수만 건 동시)
    ↓
  L0  Queue 방어 ─────────── Phase 4 (Redis Sorted Set, 트래픽 조절)
    ↓
  L1  Oversell 방어 ──────── Phase 3 (Redis DECR, 재고 초과 차단)
    ↓
  L2  Duplicate 방어 ─────── Phase 5 (DB Unique Constraint, 1인 1매)
    ↓
  L3  Idempotency 방어 ───── Phase 5 (Redis SETNX, 중복 요청 흡수)
    ↓
  L4  Async 분리 방어 ────── Phase 8 (Kafka, 후처리 장애 격리)
    ↓
Response
```

---

## 도메인 의존 관계

```
Phase 1  프로젝트 스켈레톤
   │
Phase 2  Event ──────────────────────┐
   │                                 │
Phase 3  Inventory [L1] ────────────┤
   │                                 │
Phase 4  Queue [L0] ────────────────┤
   │                                 │
Phase 5  Reservation [L2, L3] (Queue + Inventory 필요)
   │
Phase 6  Order (Reservation 필요)
   │
Phase 7  Payment (Order 필요)
   │
Phase 8  Kafka [L4] (전 도메인 이벤트 발행)
   │
Phase 9  Observability (전체 적용)
   │
Phase 10 성능 강화 + k6 부하 테스트 (전체 검증)
```

> Phase 2, 3, 4는 서로 독립적이므로 병렬 진행 가능.

---

## 요약

| Phase | PR 수 | 핵심 | 방어 레이어 |
|-------|--------|------|------------|
| 1. 스켈레톤 | 5 | 빌드·실행·테스트 기반 | - |
| 2. Event | 6 | 기반 도메인 + 캐싱 | - |
| 3. Inventory | 5 | 재고 + 동시성 제어 | **L1: Oversell** |
| 4. Queue | 5 | 대기열 + 트래픽 흡수 | **L0: Queue** |
| 5. Reservation | 7 | 임시 홀드 + 멱등성 | **L2: Duplicate, L3: Idempotency** |
| 6. Order | 5 | 주문 확정 | - |
| 7. Payment | 5 | 결제 + 상태 머신 | - |
| 8. Kafka | 4 | 비동기 후처리 | **L4: Async** |
| 9. Observability | 4 | 모니터링·추적 | - |
| 10. 성능 강화 | 4 | 부하 대응 + k6 검증 | 전체 레이어 검증 |
| **합계** | **50** | | |
