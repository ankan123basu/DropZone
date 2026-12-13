# Progress

**Current phase:** all complete · **Deadline:** 24 Dec 2026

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
- [x] GitHub Actions `ci.yml`. Runs on every push to [ankan123basu/DropZone](https://github.com/ankan123basu/DropZone/actions)

*Done when:* `docker compose up` and the app run, CI is green, and k6 proves overselling.

## Phase 2: Atomic inventory (Sun 13 Dec)

- [x] Sale warm-up to Redis. Loaded once, one minute before the start ([ADR 0004](adr/0004-sale-window-and-warm-up.md))
- [x] `reserve_stock.lua` and `release_stock.lua` ([ADR 0002](adr/0002-atomic-reservation-in-redis-lua.md))
- [x] Idempotency. Keys belong to a user, and retries resend events that may be lost ([ADR 0003](adr/0003-idempotency-and-lost-replies.md))
- [x] Per-user limit
- [x] Purchase endpoint, with the Kafka publisher stubbed behind an interface
- [x] Concurrency, idempotency and limit tests. 1,000 parallel buyers, 100 units, exactly 100 reservations

*Done when:* the concurrency test passes and k6 shows zero oversells.

## Phase 3: Auth and rate limiting (Mon 14 Dec)

- [x] Register and login with JWT ([ADR 0005](adr/0005-stateless-jwt-access-tokens.md))
- [x] Roles. Admin endpoints need ADMIN, and any endpoint not listed as public needs a login
- [x] Bucket4j limits per user and per IP ([ADR 0006](adr/0006-rate-limiting.md))
- [x] CORS. Only the frontend origin
- [x] Dev seed data: admin, demo user and demo sale
- [x] k6 scripts log in, and the rush runs with all limits active

*Done when:* protected endpoints work and a 429 comes back with Problem Details.

## Phase 4: Kafka and outbox (Tue 15 – Wed 16 Dec)

- [x] Topic config. Created at startup, because the broker does not create topics by itself
- [x] Idempotent producer with compensation ([ADR 0007](adr/0007-direct-publish-and-outbox.md))
- [x] Worker role. `APP_ROLE` is `api`, `worker` or `all`
- [x] Recovery job: republish reservations that stay in flight too long
- [x] Order consumer: idempotent, retries, DLT ([ADR 0008](adr/0008-reservation-claims-and-retries.md))
- [x] Outbox table and relay
- [x] Kafka and outbox tests
- [x] `GET /orders/me` and `GET /orders/{id}`, which no phase listed
- [x] Live failure runs: worker dead and Kafka dead while buyers arrive. Every unit accounted for

*Done when:* purchases become orders in Postgres asynchronously and duplicate events are no-ops.

## Phase 5: Payment, expiry, waiting room, SSE (Thu 17 – Fri 18 Dec)

- [x] Mock payment. A retry gets the same payment ([ADR 0009](adr/0009-payment-and-expiry.md))
- [x] Expiry job and release consumer. In a live run, 100 unpaid orders returned exactly 100 units
- [x] Waiting room and admission scheduler, 100 users per second ([ADR 0010](adr/0010-waiting-room.md))
- [x] SSE stock stream. 1,000 viewers of one sale share its Redis reads ([ADR 0011](adr/0011-live-stock-over-sse.md))
- [x] Demo drop scheduler (`demo` profile). One drop per ten minutes, however many workers run
- [x] k6 `waiting-room.js`: join, wait, buy, pay

*Done when:* the expiry test passes and the waiting room admits users in batches.

## Phase 6: Frontend (Sat 19 Dec)

- [x] `POST /admin/sales/{id}/reset` and `GET /admin/stats`, which no phase listed
- [x] Login and register
- [x] Drop page. Live stock is a shelf of shoeboxes that empties as pairs sell
- [x] Checkout and order page. Lost replies cannot buy or pay twice ([ADR 0012](adr/0012-frontend-session-and-retries.md))
- [x] My orders
- [x] Admin: create a drop, start a drop over
- [x] Live ops dashboard. Follows the newest drop by itself
- [x] CI runs the frontend tests, type check and build

*Done when:* login → join queue → admitted → buy → pay → PAID works in the browser.

## Phase 7: Observability and scale (Sun 20 Dec)

- [x] JSON logs and custom metrics ([ADR 0013](adr/0013-observability.md))
- [x] Prometheus and the Grafana dashboard, provisioned from files, no login needed
- [x] Jaeger tracing (local). One purchase is one trace, also across the outbox
- [x] `docker-compose.app.yml`: api x3, worker, Nginx, website, resource limits ([ADR 0014](adr/0014-load-balancer.md))
- [x] Final k6 runs and `LOAD_TEST_REPORT.md`: 2,000 attempts per second, 0 oversold, 0 errors

*Done when:* graphs and numbers are saved and the report is written.

## Phase 8: Resilience (Mon 21 – Tue 22 Dec)

- [x] Reconciliation job, endpoint, metric, admin page and test ([ADR 0015](adr/0015-reconciliation.md))
- [x] `scripts/chaos.ps1` kills Kafka, Redis, the worker, an API instance or Postgres during a sale. All pass
- [x] The crash tests found a missing index on `orders.user_id` (V2 migration) and a slow worker restart
- [x] Sent outbox events are deleted after a week
- [x] Multi-arch Docker workflow pushing to GHCR, after the tests have passed
- Optional deployment: skipped (13 Dec). The demo GIF and the two-command local run show the project instead

*Done when:* chaos runs end with reconciliation passing.

## Phase 9: Docs and polish (Wed 23 – Thu 24 Dec)

- [x] Final README
- [x] `ARCHITECTURE.md` with diagrams, guarantees and data model
- [x] ADRs complete (16)
- [x] `API.md`
- [x] Demo GIF and Grafana screenshot
- [x] Code cleanup: empty placeholder files and outdated notes removed
- [x] Redesign: hard outlines and shadows, each drop with its own colour. Softened after a review, because it was too bright
- [x] A 3D shoe on the home and drop pages, with a drawing as fallback ([ADR 0016](adr/0016-3d-shoe.md))

## Deferred work

- The worker loads sales into Redis, so a sale cannot open while every worker is down. Run two in production.
- `/actuator/prometheus` needs no login, so that Prometheus can read it. The production proxy must not forward it.
- HTTP/2 needs HTTPS, so it comes with the production setup (ADR 0014).
- The two rate limits cost six Redis calls per purchase. One script for both would free API capacity.
- `soak.js` has not been written.
- New API instances are slow until Java has warmed up (load test report, section 7). Send practice traffic before a drop.

## Differences from the original plan

- A bright neobrutalist website instead of the dark look, with three.js and React Three Fiber for a 3D shoe (ADR 0016).
- An index on `orders(user_id, created_at)`, which the data model does not list.
- One chaos script with a parameter instead of one script per failure. It also covers Postgres and the API.
- JSON logs come from Spring Boot itself, so there is no logstash-logback-encoder and no `logback-spring.xml`.
- A `docker` profile, because `prod` refuses the example JWT secret and has no demo accounts.
- Resetting a sale replaces it with a new one instead of refilling it. Late events of the old run could otherwise change
  the new stock.
- Waiting room: `sale:{id}:queue` and `sale:{id}:admitted` instead of `queue:{saleId}` and one `admit:` key per user.
  Admission belongs to the logged-in user, so there is no separate token to send (ADR 0010).
- Redis: a `sale:{id}:config` hash with the sale window and limit replaces `sale:{id}:status` (ADR 0004).
- Redis: idempotency keys are `sale:{id}:idem:{userId}:{key}` instead of `idem:{key}` (ADR 0003).
- Redis: `sale:{id}:released` instead of `released:{saleId}`, plus a new `sale:{id}:inflight`, so that all keys of a sale
  share one cluster slot (ADR 0002).
