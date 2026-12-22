# Tomato Live — Real-Time Food Delivery Backend

Built for **India AI Open — Round 2** using Java 21, Spring Boot 3.5, PostgreSQL, and Redis GEO, deployed on Render.

- **Live API Base URL:** `https://tomato-live-pxsj.onrender.com`
- **Swagger / OpenAPI Docs:** `https://tomato-live-pxsj.onrender.com/docs`

## Key Features
- **Auth & RBAC:** JWT authentication across 4 roles (`CUSTOMER`, `RESTAURANT`, `RIDER`, `ADMIN`).
- **Order State Machine & Idempotency:** Strict transitions (`PLACED -> ACCEPTED -> READY -> PICKED_UP -> DELIVERED / CANCELLED`) with `Idempotency-Key` protection.
- **Verified Payments:** HMAC-SHA256 webhook signature verification (`POST /api/payments/webhook`).
- **Rider Geo Tracking:** Real-time rider pings stored in Redis GEO (`riders:geo`) with 60s TTL expiry (`riders:seen`).
- **Dispatch Engine:** Asynchronous queue, 30s offer timeout & auto-reassign, rider capacity checks (`User.cap`), and PostgreSQL `PESSIMISTIC_WRITE` locks preventing double assignment.
- **Live Tracking (SSE + ETA):** Server-Sent Events stream (`GET /api/orders/{id}/track`) pushing live coordinates, distance, and ETA every 3 seconds.
- **AI Order Support:** `POST /api/support/ask` powered by Gemini API with live PostgreSQL order context fallback.

## Core Endpoints
| Method | Endpoint | Purpose |
| :--- | :--- | :--- |
| `POST` | `/api/eval/actors` | Seed riders, restaurants, and customers with JWT tokens |
| `POST` | `/api/orders` | Create order (requires `Idempotency-Key` header) |
| `POST` | `/api/orders/{id}/status` | Transition order status |
| `POST` | `/api/payments/webhook` | Verify HMAC-SHA256 payment webhook |
| `POST` | `/api/riders/{id}/location` | Update rider lat/lng in Redis GEO |
| `GET` | `/api/riders/{id}/offers` | Fetch active pending delivery offers |
| `POST` | `/api/riders/{id}/offers/{offerId}/accept` | Accept offer atomically |
| `GET` | `/api/orders/{id}/track` | SSE live tracking and ETA stream |
| `POST` | `/api/support/ask` | AI support assistant with live order context |

## Tech Stack
- **Backend:** Java 21, Spring Boot 3.5, Spring Security (JWT), Spring Data JPA
- **Database:** PostgreSQL
- **Cache / Geo:** Redis GEO
- **AI:** Google Gemini API (`gemini-2.0-flash`) with deterministic fallback
- **Deployment:** Docker on Render