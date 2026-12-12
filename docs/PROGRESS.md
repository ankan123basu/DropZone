# Progress

**Current phase:** 1, Foundation · **Deadline:** 24 Dec 2026

Update this file after every feature: tick the box and add one line on what was done.

## Setup

- [x] Repository skeleton: directory tree, root config, starter docs

## Phase 1: Foundation (Sat 12 Dec)

- [x] `infra/docker-compose.yml`: Postgres, Redis, Kafka (KRaft), Kafka UI. Health-checked, bound to 127.0.0.1
- [x] Spring Boot skeleton with profiles. Spring Boot 4.2.0, dev and prod profiles, health probes, JaCoCo report
- [x] Flyway V1 schema. All six tables from the data model, with constraints and indexes
- [x] Product and sale entities, admin create endpoints. Also the public `GET /sales` and `GET /sales/{id}`, which no phase listed
- [x] Global error handling (Problem Details). Stable `code` and `requestId` on every error
- [x] Correlation ID filter. `X-Request-Id` in logs and responses; unsafe client values are replaced
- [x] Swagger UI at `/swagger-ui.html`
- [x] Testcontainers base class. Postgres now; Redis joins in Phase 2 and Kafka in Phase 4
- [x] Naive purchase endpoint (`naive` profile only). Plain check-then-insert, no artificial delay
- [x] k6 `naive-oversell.js`. Three runs sold 184, 157 and 139 pairs from a stock of 100
- [ ] GitHub Actions `ci.yml`. Written, and the same build passes on JDK 21 in a Linux container; needs a GitHub repo to run

*Done when:* `docker compose up` and the app run, CI is green, and k6 proves overselling.

## Phase 2: Atomic inventory (Sun 13 Dec)

- [ ] Sale warm-up to Redis
- [ ] `reserve_stock.lua` and `release_stock.lua`
- [ ] Idempotency
- [ ] Per-user limit
- [ ] Purchase endpoint, with the Kafka publisher stubbed behind an interface
- [ ] Concurrency, idempotency and limit tests

*Done when:* the concurrency test passes and k6 shows zero oversells.

## Phase 3: Auth and rate limiting (Mon 14 Dec)

- [ ] Register and login with JWT
- [ ] Roles
- [ ] Bucket4j limits per user and per IP
- [ ] CORS

*Done when:* protected endpoints work and a 429 comes back with Problem Details.

## Phase 4: Kafka and outbox (Tue 15 – Wed 16 Dec)

- [ ] Topic config
- [ ] Idempotent producer with compensation
- [ ] Worker role
- [ ] Order consumer: idempotent, retries, DLT
- [ ] Outbox table and relay
- [ ] Kafka and outbox tests

*Done when:* purchases become orders in Postgres asynchronously and duplicate events are no-ops.

## Phase 5: Payment, expiry, waiting room, SSE (Thu 17 – Fri 18 Dec)

- [ ] Mock payment
- [ ] Expiry job and release consumer
- [ ] Waiting room and admission scheduler
- [ ] SSE stock stream
- [ ] Demo drop scheduler

*Done when:* the expiry test passes and the waiting room admits users in batches.

## Phase 6: Frontend (Sat 19 Dec)

- [ ] Login and register
- [ ] Drop page
- [ ] Checkout and order page
- [ ] My orders
- [ ] Admin
- [ ] Live ops dashboard

*Done when:* login → join queue → admitted → buy → pay → PAID works in the browser.

## Phase 7: Observability and scale (Sun 20 Dec)

- [ ] JSON logs and custom metrics
- [ ] Prometheus and the Grafana dashboard
- [ ] Jaeger tracing (local)
- [ ] `docker-compose.app.yml`: api x3, worker, Nginx, resource limits
- [ ] Final k6 runs and `LOAD_TEST_REPORT.md`

*Done when:* graphs and numbers are saved and the report is written.

## Phase 8: Resilience (Mon 21 – Tue 22 Dec)

- [ ] Reconciliation job, endpoint and test
- [ ] Chaos scripts, with expected outcomes in `ARCHITECTURE.md`
- [ ] Multi-arch Docker workflow pushing to GHCR
- [ ] Optional: deployment

*Done when:* chaos runs end with reconciliation passing.

## Phase 9: Docs and polish (Wed 23 – Thu 24 Dec)

- [ ] Final README
- [ ] `ARCHITECTURE.md` with diagrams
- [ ] ADRs complete
- [ ] `API.md`
- [ ] Demo GIF and screenshots
- [ ] Code cleanup and final full test run

## Deferred work

- Dev seed data (admin, demo user, demo sale): Phase 3, because it needs BCrypt from the auth work.
- Admin endpoints are open until Phase 3. The dev profile listens on 127.0.0.1 only.
- JaCoCo 70% check: Phase 2 onwards, as `inventory`, `order`, `outbox` and `payment` gain code.

## Open design questions

Gaps in the spec to settle before the phase that needs them.

1. **Idempotency key scope (Phase 2).** `idem:{key}` is not tied to a user or sale, so one user sending another
   user's key would receive that user's reservation. Proposal: `idem:{saleId}:{userId}:{key}`.
2. **Compensation and the idempotency key (Phases 2 and 4).** If the Kafka publish fails and the stock is released
   but the idempotency key stays, the client's retry receives a reservation that no longer exists.
   Proposal: the compensating release also deletes that key.
3. **Ambiguous publish timeouts (Phase 4).** A timed-out publish may still have reached Kafka. Releasing the stock
   then allows an order for a unit that has been resold, which is an oversell. The worker needs a way to
   reject events for released reservations.
4. **In-flight reservations (Phases 2 and 8).** Reconciliation needs `in_flight_reservations`, but no Redis key
   tracks them. Proposal: the reserve script also records each reservation in a per-sale sorted set.
