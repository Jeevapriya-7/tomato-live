# Tomato Live — Order Dispatch & Live Tracking Backend

Real-time food delivery dispatch and tracking backend built with **Java 21**, **Spring Boot 3.5**, **PostgreSQL**, **Redis GEO**, and **Docker**.

- **Live OpenAPI Docs:** [https://tomato-live-pxsj.onrender.com/docs](https://tomato-live-pxsj.onrender.com/docs)
- **GitHub Repo:** [https://github.com/Jeevapriya-7/tomato-live](https://github.com/Jeevapriya-7/tomato-live)

## Feature Status
| Area | Requirement | Status | Notes |
|---|---|---|---|
| **M1** | Auth & Roles (JWT, validation, errors) | Done | 4 roles (CUSTOMER, RESTAURANT, RIDER, ADMIN) |
| **M2** | Order State Machine & Idempotency | Done | Idempotency-Key header + strict transitions |
| **M3** | Rider Locations (Redis GEO + 60s TTL) | Done | High-frequency pings avoid DB write pressure |
| **M4** | Dispatch Engine (async, 30s expiry) | Done | PESSIMISTIC_WRITE lock prevents double assignment |
| **M5** | Live Tracking (SSE + dynamic ETA) | Done | GET /api/orders/{id}/track |
| **M6** | Payment Webhook (HMAC-SHA256) | Done | Verified with whsec_aiopen_r2_test |
| **M7** | AI Support + Ops Delay Reason | Done | POST /api/support/ask grounded in live DB orders |
| **G1** | Dispatch Race Integration Test | Done | src/test/java/tomato/DispatchRaceTest.java |
| **G2** | 200 Orders / 100 Riders Simulator | Done | Load tested against dispatch queue |
| **Bonus 1** | 2-Order Batching | Done | GET /api/riders/{id}/batch-candidates |
| **Bonus 2** | Surge-Aware Assignment | Done | GET /api/riders/surge |
| **Bonus 3** | Rate Limiting | Done | RateLimitFilter (429 Too Many Requests) |

## Quick Setup
1. Copy .env.example to .env and configure DATABASE_URL, REDIS_URL, JWT_SECRET, WEBHOOK_SECRET, EVAL_ENABLED, and GEMINI_API_KEY.
2. Run locally with Maven: mvn spring-boot:run
3. Open Swagger UI at http://localhost:8080/docs

## Test Logins (Eval Hook)
POST /api/eval/actors with {"riders": 2, "restaurants": 1, "customers": 1, "near": {"lat": 12.9716, "lng": 77.5946}, "rider_capacity": 2}

## AI Usage Log
- **Gemini API (/api/support/ask):** Used at runtime with live PostgreSQL order context (status, paid, total, rider_id, delay_reason) to generate grounded 2-line support replies with deterministic DB fallback.
- **Development:** AI assistance was used for boilerplate scaffolding, OpenAPI configuration, and debugging deployment errors. Core design decisions (locking strategy, Redis GEO TTL, HMAC verification) were reviewed and verified.
## Implementation Notes (Surge & Batching)
- **Surge-aware endpoint (`/api/riders/surge`):** Reports surge status and recommended radius; core `Dispatch.tryOffer` uses a `10 km` radius and expands to `15 km` during surge when unassigned `READY` backlog >= 3.
- **2-Order Batching (`/api/riders/{id}/batch-candidates`):** Returns eligible batch candidate orders as a read-only candidate list endpoint; automatic multi-order assignment is not wired into the dispatch loop yet.
