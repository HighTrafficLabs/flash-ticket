# ⚡ Flash Ticket

> 대규모 트래픽을 견디는 선착순 티켓 예매 플랫폼

수만 명이 동시에 몰리는 티켓팅 환경에서도 **중복 예매 없이**, **재고 정합성을 보장**하며, **안정적으로 동작**하는 것을 목표로 합니다.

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
| **Database** | PostgreSQL |
| **Cache / 분산 조율** | Redis |
| **Messaging** | Apache Kafka |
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

### 왜 헥사고날인가?

- **도메인 보호** — 비즈니스 로직이 Redis, Kafka, JPA 등 인프라 기술에 의존하지 않음
- **테스트 용이성** — 포트를 Mock으로 교체해 도메인 로직만 빠르게 단위 테스트
- **인프라 교체 자유** — Redis → Memcached, Kafka → RabbitMQ 등 어댑터만 교체하면 끝
- **의존성 방향 통일** — 모든 의존성이 바깥에서 안쪽(도메인)으로 향함

### 핵심 도메인

```
event → queue → inventory → reservation → order → payment
```

- **Event** — 공연·경기 등 이벤트 정보
- **Queue** — Redis 기반 대기열 관리
- **Inventory** — 좌석·티켓 재고 관리 (원자적 차감)
- **Reservation** — 임시 예매 홀드 (TTL 기반)
- **Order** — 확정 주문 생성
- **Payment** — 결제 처리 및 검증

---

## 설계 원칙

### 헥사고날 레이어 규칙
- **Domain** — 순수 자바, 프레임워크 어노테이션 금지, 외부 의존 없음
- **Application (Ports)** — Use Case 인터페이스(inbound) + Repository 인터페이스(outbound)
- **Adapter (Inbound)** — REST Controller, 요청/응답 DTO 변환
- **Adapter (Outbound)** — JPA Repository, Redis Client, Kafka Producer 구현체

### 동시성 제어
- Redis 원자적 연산으로 대기열·재고 관리
- DB 레벨 락으로 크리티컬 섹션 보호
- 멱등성 키를 통한 중복 요청 방어
- 단일 노드를 가정하지 않는 분산 환경 설계

### 성능
- N+1 쿼리 방지
- 핫 데이터 캐싱 (이벤트 상세 등)
- 페이지네이션 필수 적용
- 비핵심 작업은 Kafka를 통한 비동기 처리

---

## 시작하기

### 사전 요구사항

- Java 25
- Docker & Docker Compose (PostgreSQL, Redis, Kafka)

### 실행

```bash
# 인프라 실행
docker-compose up -d

# 애플리케이션 빌드 & 실행
./gradlew bootRun

# 테스트
./gradlew test

# 코드 포맷팅
./scripts/format-changed.sh
```

---

## 프로젝트 구조 (예정)

```
src/main/java/com/flashticket/
│
├── domain/                          # DOMAIN CORE (순수 자바)
│   ├── event/
│   │   ├── model/                   #   엔티티, VO, 도메인 이벤트
│   │   └── service/                 #   도메인 서비스
│   ├── queue/
│   ├── inventory/
│   ├── reservation/
│   ├── order/
│   └── payment/
│
├── application/                     # APPLICATION LAYER (포트 + 유스케이스)
│   ├── port/
│   │   ├── in/                      #   Inbound Port (Use Case 인터페이스)
│   │   └── out/                     #   Outbound Port (Repository 인터페이스)
│   └── service/                     #   유스케이스 구현체 (포트 조합)
│
├── adapter/                         # ADAPTER LAYER (외부 세계와의 접점)
│   ├── in/
│   │   └── web/                     #   REST Controller, Request/Response DTO
│   └── out/
│       ├── persistence/             #   JPA Entity, Repository 구현체
│       ├── redis/                   #   Redis 어댑터 (대기열, 멱등성, 홀드)
│       └── messaging/               #   Kafka Producer/Consumer
│
└── global/                          # 공통 설정, 예외, 유틸
    ├── config/
    └── error/
```

---

## 테스트 전략

- **단위 테스트** — 비즈니스 로직 검증
- **통합 테스트** — Testcontainers로 실제 인프라 위에서 검증
- **동시성 테스트** — 재고 차감, 중복 예매 등 경합 시나리오 검증
- **회귀 테스트** — 버그 수정 시 반드시 재현 테스트 추가

---

## License

This project is for educational and portfolio purposes.
