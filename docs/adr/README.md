# Architecture decision records

One file per significant design choice, named `NNNN-title.md` and numbered in order.
Copy [0000-template.md](0000-template.md) to start a new one, then add it to the table.

| # | Decision | Status |
|---|---|---|
| [0001](0001-time-ordered-uuids.md) | Time-ordered UUIDs as primary keys | Accepted |
| [0002](0002-atomic-reservation-in-redis-lua.md) | Reserve stock with one atomic Redis Lua script | Accepted |
| [0003](0003-idempotency-and-lost-replies.md) | Idempotency keys and lost replies | Accepted |
| [0004](0004-sale-window-and-warm-up.md) | Redis's clock opens the sale, and lost stock is never reloaded | Accepted |
| [0005](0005-stateless-jwt-access-tokens.md) | Stateless JWT access tokens | Accepted |
| [0006](0006-rate-limiting.md) | Rate limits per user and per IP | Accepted |
| [0007](0007-direct-publish-and-outbox.md) | Publish directly on the hot path, use an outbox for database changes | Accepted |
| [0008](0008-reservation-claims-and-retries.md) | Claim each reservation once, and retry by kind of failure | Accepted |
| [0009](0009-payment-and-expiry.md) | One row lock decides between paying and expiring | Accepted |
| [0010](0010-waiting-room.md) | A waiting room that admits users, not tokens | Accepted |
| [0011](0011-live-stock-over-sse.md) | Live stock over server-sent events | Accepted |
| [0012](0012-frontend-session-and-retries.md) | Frontend session, retries and lost replies | Accepted |
| [0013](0013-observability.md) | Metrics, logs and traces | Accepted |
| [0014](0014-load-balancer.md) | Several API instances behind Nginx | Accepted |
| [0015](0015-reconciliation.md) | Checking that stock and orders add up | Accepted |
| [0016](0016-3d-shoe.md) | A 3D shoe that never delays a purchase | Accepted |
