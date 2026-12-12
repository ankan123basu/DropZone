# 0006. Rate limits per user and per IP

**Status:** Accepted
**Date:** 2026-12-12

## Context

Bots send far more requests than people, and login needs protection from password guessing. The limits must hold across
all API instances.

## Decision

Bucket4j token buckets stored in Redis, applied after authentication:

| Limit | Default |
|---|---|
| Login and registration, per IP | 10 per minute |
| Purchase, per user | 10 per 10 seconds |
| Purchase, per IP | 100 per 10 seconds |

A rejected request gets 429 with a `Retry-After` header. The user's limit is checked before the IP's, so one person's
rejected clicks do not use up the allowance of everyone on the same network.

If the limiter itself fails, the request is **allowed**. The reserve script needs Redis too, so stock stays safe.

## Alternatives considered

- **In-memory buckets:** fast, but three instances would allow three times the limit.
- **Limits in Nginx only:** it knows the IP but not the user. Still useful as an outer layer.
- **Rejecting requests when the limiter fails:** a Redis problem would then also block every login.

## Consequences

- Each bucket check costs two Redis round trips, so a purchase makes five in total.
- The client IP is only correct behind a proxy if the app trusts that proxy's `X-Forwarded-For`. Only the prod and
  loadtest profiles do. Elsewhere the header is ignored, so it cannot be used to dodge a limit.

## Failure modes

- **Many users share one IP:** they can reach the IP limit together. It is set well above the user limit and can be
  raised with `RATE_LIMIT_PURCHASE_PER_IP`.
- **An attacker uses many IPs or accounts:** these limits slow them down but do not stop them. The per-user purchase
  limit still caps what each account can buy.
- **Redis is down:** password guessing is not limited until it returns.
