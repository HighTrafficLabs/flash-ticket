# ⚡ Flash Ticket

> 요청이 몰리는 상황을 가정하고 만드는 선착순 티켓 예매 플랫폼 (개발 중)

수만 명이 동시에 몰리는 티켓팅 환경에서도 **중복 예매 없이**, **재고 정합성을 보장**하며, **안정적으로 동작**하는 것을 목표로 합니다.

---

## 구현 현황

| 단계 | 내용 | 상태 |
|------|------|------|
| **Event** | 등록·조회 API, 상세 조회 Redis 캐시 | 구현 |
| **Inventory** | 비관적 락(`SELECT ... FOR UPDATE`) 기반 차감·복원 | 구현 |
| **Queue** | Redis Sorted Set 대기열, 정원 기반 통과 처리, 순번 조회, SSE 상태 전달 | 구현 |
| **Reservation** | TTL 임시 홀드, 멱등성 키, 대기열 통과 여부 확인 | 예정 |
| **Order · Payment** | 주문 확정, 결제 상태 관리 | 예정 |
| **Kafka 후처리** | 알림·로깅 비동기 분리 | 예정 |
| **관측성 · 부하 테스트** | 메트릭 수집, k6 시나리오 측정 | 예정 |

부하 테스트 전이므로 처리량은 아직 측정하지 않았습니다. 세부 계획은 [작업 계획](docs/WORK_PLAN.md), 설계 결정은 [ADR](docs/ADR.md)에 있습니다.

---

## 핵심 목표

| 목표 | 설명 |
|------|------|
| **버스트 트래픽 대응** | 오픈 순간 집중되는 수만 건의 동시 요청을 안정적으로 처리 |
| **중복 방지** | 동일 사용자의 중복 예매·주문 생성을 원천 차단 |
| **재고 정합성** | 좌석·티켓 재고의 정확한 차감과 일관성 유지 |
| **Stateless 서버** | 애플리케이션 서버의 수평 확장이 자유로운 구조 |
| **비동기 후처리** | 결제 알림, 로깅 등 비핵심 작업의 비동기 처리 |
| **운영 관측성** | 프로덕션 환경에서의 모니터링과 장애 대응 |

---

## 기술 스택

| 구분 | 기술 |
|------|------|
| **Language** | Java 25 |
| **Framework** | Spring Boot 4.0 |
| **Build** | Gradle |
| **Database** | PostgreSQL (스키마는 Flyway로 관리) |
| **Cache / 분산 조율** | Redis |
| **Messaging** | Apache Kafka (예정) |
| **Testing** | JUnit 5, Testcontainers |

---

## 아키텍처

**Hexagonal Architecture (Ports & Adapters)** 를 채택하여 도메인 로직을 외부 인프라로부터 완전히 격리합니다.

```
                         ┌─────────────┐
                         │   Client    │
                         └──────┬──────┘
                                │
  ══════════════════════════════╪══════════════════════════════
  ║            Inbound Adapters (Driving Side)                ║
  ║                    ┌────────▼────────┐                    ║
  ║                    │  REST Controller │                   ║
  ║                    └────────┬────────┘                    ║
  ══════════════════════════════╪══════════════════════════════
                                │
                     ┌──────────▼──────────┐
                     │    Inbound Ports     │
                     │   (Use Case 인터페이스) │
                     └──────────┬──────────┘
                                │
  ┌─────────────────────────────┼─────────────────────────────┐
  │                      DOMAIN CORE                          │
  │                                                           │
  │   Event → Queue → Inventory → Reservation → Order → Payment  │
  │                                                           │
  │   • 순수 비즈니스 로직 (프레임워크 의존 없음)                │
  │   • 도메인 모델, 도메인 서비스, 도메인 이벤트               │
  └─────────────────────────────┼─────────────────────────────┘
                                │
                     ┌──────────▼──────────┐
                     │   Outbound Ports    │
                     │  (Repository 인터페이스) │
                     └──────────┬──────────┘
                                │
  ══════════════════════════════╪══════════════════════════════
  ║           Outbound Adapters (Driven Side)                 ║
  ║                                                           ║
  ║  ┌────────────┐  ┌───────────┐  ┌────────────┐           ║
  ║  │   Redis    │  │ PostgreSQL│  │   Kafka    │           ║
  ║  │            │  │           │  │            │           ║
  ║  │ • 대기열   │  │ • 예매    │  │ • 비동기   │           ║
  ║  │ • 멱등성키 │  │ • 주문    │  │   이벤트   │           ║
  ║  │ • 임시홀드 │  │ • 결제    │  │ • 알림     │           ║
  ║  └────────────┘  └───────────┘  └────────────┘           ║
  ══════════════════════════════════════════════════════════════
```

> 목표 구조입니다. Kafka 어댑터와 예매·주문·결제, 멱등성 키·임시 홀드는 아직 구현 전입니다.

### 왜 헥사고날인가?

- **도메인 보호** — 비즈니스 로직이 Redis, Kafka, JPA 등 인프라 기술에 의존하지 않음
- **테스트 용이성** — 포트를 Mock으로 교체해 도메인 로직만 빠르게 단위 테스트
- **인프라 교체 자유** — Redis → Memcached, Kafka → RabbitMQ 등 어댑터만 교체
- **의존성 방향 통일** — 모든 의존성이 바깥에서 안쪽(도메인)으로 향함

### 핵심 도메인

```
event → queue → inventory → reservation → order → payment
```

- **Event** — 공연·경기 등 이벤트 정보
- **Queue** — Redis 기반 대기열 관리
- **Inventory** — 좌석·티켓 재고 관리 (비관적 락 기반 차감)
- **Reservation** (예정) — 임시 예매 홀드 (TTL 기반)
- **Order** (예정) — 확정 주문 생성
- **Payment** (예정) — 결제 처리 및 검증

---

## 설계 원칙

### 헥사고날 레이어 규칙
- **Domain** — 순수 자바, 프레임워크 어노테이션 금지, 외부 의존 없음
- **Application (Ports)** — Use Case 인터페이스(inbound) + Repository 인터페이스(outbound)
- **Adapter (Inbound)** — REST Controller, 요청/응답 DTO 변환
- **Adapter (Outbound)** — JPA Repository, Redis Client 구현체 (Kafka Producer 예정)

### 동시성 제어
- 재고 차감·복원은 DB 비관적 락으로 보호
- 대기열 진입·통과·이탈은 각각 Lua 스크립트 하나로 원자적으로 처리하고, 순서는 `INCR` 번호표로 결정
- 멱등성 키를 통한 중복 요청 방어 (예정)
- 동시 통과 인원은 이벤트별 정원을 넘지 않으며, 스케줄러가 여러 인스턴스에서 실행돼도 유지됨 ([ADR-005](docs/ADR.md))
- Redis 장애 시 대기열은 진입을 허용하지 않고 503을 반환 (fail-closed)

### 성능
- N+1 쿼리 방지
- 핫 데이터 캐싱 (이벤트 상세 등)
- 페이지네이션 필수 적용
- 비핵심 작업은 Kafka를 통한 비동기 처리 (예정)

---

## 시작하기

### 사전 요구사항

- Java 25
- Docker & Docker Compose (PostgreSQL, Redis, Kafka)

### 실행

```bash
# 인프라 실행
docker compose up -d --wait postgres redis

# 애플리케이션 빌드 & 실행
./gradlew bootRun

# 테스트
./gradlew test

# 코드 포맷팅
./scripts/format-changed.sh
```

로컬의 다른 DB·Redis와 겹치지 않도록 기본 포트 대신 아래 포트를 사용합니다. 포트를 바꾸려면 환경 변수를 셸에서 `export`해야 합니다. `docker compose`는 `.env` 파일을 스스로 읽지만 애플리케이션은 읽지 않습니다.

| 대상 | 기본 호스트 포트 | 환경 변수 |
|------|------------------|-----------|
| PostgreSQL | 15432 | `FLASH_POSTGRES_PORT` |
| Redis | 16379 | `FLASH_REDIS_PORT` |

DB 스키마는 애플리케이션 기동 시 Flyway가 `src/main/resources/db/migration`의 스크립트로 생성합니다.

### 프론트엔드

`frontend/`에 SvelteKit 3으로 만든 예매 화면이 있습니다. 공연 목록과 상세, 대기실, 입장 화면까지 동작하며 좌석 선택은 아직 없습니다. Node 24가 필요합니다.

```bash
cd frontend
npm ci
npm run dev          # http://localhost:5173, /api는 localhost:8080으로 전달

npm run check        # 타입 검사
npm run lint         # Prettier, ESLint
npm run test:unit -- --run

npx playwright install chromium   # 처음 한 번
npm run test:e2e     # 백엔드 없이 가짜 서버로 실행
```

다른 주소의 백엔드에 붙이려면 `BACKEND_URL=http://localhost:18080 npm run dev`처럼 실행합니다. `npm run build`는 정적 파일을 `frontend/build`에 만듭니다. 배포할 때는 없는 경로를 `200.html`로 돌려주고, `/api`는 같은 도메인에서 백엔드로 넘겨야 합니다. 순번을 SSE로 받으므로 프록시의 응답 버퍼링도 꺼야 합니다.

---

## 프로젝트 구조

```
src/main/java/com/flashticket/
├── domain/                  # 순수 자바 도메인 모델
│   ├── event/
│   ├── inventory/
│   └── queue/
├── application/
│   ├── port/in/             # Use Case 인터페이스
│   ├── port/out/            # Repository·캐시·ID 생성 인터페이스
│   └── service/             # 유스케이스 구현체
├── adapter/
│   ├── in/web/              # REST Controller, DTO
│   ├── in/scheduler/        # 대기열 통과 스케줄러
│   └── out/
│       ├── persistence/     # JPA Entity, Repository 구현체
│       ├── redis/           # 이벤트 캐시, 대기열
│       └── id/              # Snowflake ID 생성기
└── global/exception/        # 공통 예외 처리
```

---

## 테스트 전략

- **단위 테스트** — 비즈니스 로직 검증
- **통합 테스트** — Testcontainers로 실제 인프라 위에서 검증
- **동시성 테스트** — 재고 100장에 200개 스레드가 동시에 차감하는 등 경합 시나리오 검증
- **회귀 테스트** — 버그 수정 시 반드시 재현 테스트 추가

---

## License

This project is for educational and portfolio purposes.
