# Project Overview

This project is a high-traffic ticketing and first-come reservation platform.

Primary goals:
- handle burst traffic safely
- prevent duplicate reservation/order creation
- maintain consistency for inventory and reservation flows
- keep application servers stateless
- support async post-processing
- remain observable in production

# Tech Stack

- Backend: Spring Boot
- Language: Java 21
- Build: Gradle
- DB: PostgreSQL
- Cache/coordination: Redis
- Messaging: Kafka
- Tests: JUnit5, Testcontainers

# Architecture Principles

- Controllers must stay thin.
- Business logic belongs in services.
- Persistence logic belongs in repositories.
- Public DTOs must be separated from entities.
- Use Redis for queue state, idempotency keys, and short-lived reservation holds.
- Use Kafka for non-critical async side effects.
- Keep critical transaction scope minimal.

# Critical Domains

- event
- queue
- inventory
- reservation
- order
- payment

# Performance Rules

- Avoid N+1 queries.
- Use pagination for list endpoints.
- Cache hot event detail reads where appropriate.
- Avoid repeated downstream calls in loops.
- Prefer async processing for non-critical side effects.

# Concurrency Rules

- Every reservation/order creation flow must consider duplicate requests.
- Inventory updates must explicitly consider race conditions.
- Use Redis atomic operations or DB locking only where necessary.
- Never assume a single-node environment.

# Testing Rules

- Any bug fix should include a regression test when feasible.
- Critical flows should include integration tests.
- Concurrency-sensitive flows should include contention-focused tests if practical.

# Safety Constraints

Never modify unless explicitly required:
- .env files
- secrets
- lockfiles
- already-applied migration history
- unrelated infra configs

# Change Style

- Prefer minimal safe diffs.
- Preserve existing patterns.
- Explain risk when touching reservation, inventory, order, or payment flows.