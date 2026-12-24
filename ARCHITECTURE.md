# Tomato Live — Architecture

## High-Level Flow
`Customer / Restaurant / Rider` -> `Spring Boot API (JWT RBAC)` -> `PostgreSQL (Users, Orders, Offers)` + `Redis GEO (riders:geo, riders:seen)` -> `Async Dispatch Worker (Queue + 30s Expiry)` -> `SSE Gateway (/api/orders/{id}/track)` + `AI Support (/api/support/ask)`

## Core Design Decisions
1. **Preventing Double Assignment:** Uses PostgreSQL `PESSIMISTIC_WRITE` row locks (`SELECT ... FOR UPDATE`) inside `@Transactional` when a rider accepts an offer, verifying `riderId == null` and active order count `< User.cap`.
2. **Late Offer Acceptance (after 30s):** A scheduled sweeper marks `PENDING` offers past `expiresAt` as `EXPIRED` and re-enqueues the order. Late accept calls check `status == "PENDING"` and `expiresAt.isAfter(now)` and return `409 Conflict`.
3. **Scaling Location Writes:** High-frequency 5s rider pings write directly to Redis GEO (`riders:geo`) with a 60s TTL heartbeat key (`riders:seen`), avoiding PostgreSQL write pressure.
4. **Idempotency:** Orders enforce `(customer_id, idem_key)` uniqueness. Payment webhooks verify `HMAC-SHA256(secret, "<t>.<rawBody>")` and track processed event IDs.

## Data Model
- **users:** `id`, `email`, `pass`, `role`, `cap`, `lat`, `lng`
- **orders:** `id`, `customerId`, `restaurantId`, `riderId`, `status`, `total`, `paid`, `idemKey`, `created`
- **offers:** `id`, `orderId`, `riderId`, `status`, `expiresAt`
## System Architecture Diagram
```mermaid
flowchart LR
    Client[Client / Evaluator] -->|JWT + REST| API[Spring Boot 3.5 API on Render]
    Client -->|SSE /track| API
    API -->|PESSIMISTIC_WRITE Lock| PG[(PostgreSQL)]
    API -->|GEO + 60s TTL| RD[(Redis)]
    API -->|Order Context| AI[Gemini 2.5 Flash API]
    PG -->|DB Retry Sweep| API
```
