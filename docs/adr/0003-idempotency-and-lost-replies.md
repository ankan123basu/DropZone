# 0003. Idempotency keys and lost replies

**Status:** Accepted
**Date:** 2026-12-12

## Context

Clients retry when a request times out, and the first attempt may have succeeded. A retry must not buy a second unit,
and it must not report success for a purchase that will never become an order.

The second half came from a load test. Right after startup, 91 reservations were made in Redis but the app timed out
waiting for the replies and returned 503. A retry would have found the idempotency key and returned "accepted",
although no event had been sent. The buyer would have waited for an order that was never coming.

## Decision

1. The key is stored per sale **and per user**: `sale:{id}:idem:{userId}:{key}`. One user's key can never return
   another user's reservation.
2. Each reservation stays in an in-flight set until the worker claims it. A retry that finds its reservation still in
   flight **publishes the event again**. Consumers ignore duplicates.
3. If the first publish fails, the unit is released and the key is deleted, so the same key can buy again.
4. If a *republish* fails, the unit is **not** released, because the first event may have been sent.

## Alternatives considered

- **Global keys (`idem:{key}`):** one user could receive another's reservation by sending the same key.
- **Never publishing on a retry:** produces no duplicates, but loses the purchase in the case above.
- **Storing a "published" flag after sending:** the app can crash between sending and setting the flag, so a retry
  still could not trust it.

## Consequences

- An event can be published more than once, so the order consumer must be idempotent
  ([0008](0008-reservation-claims-and-retries.md)).
- In-flight entries hold the reservation, user and key, so a stranded unit can be recovered from Redis alone.

## Failure modes

- **The client never retries after a timeout:** the unit stays reserved without an order. This undersells but never
  oversells. The recovery job publishes it again after a minute, and the unpaid order then expires.
- **A timed-out publish had actually reached Kafka:** releasing the unit could then lead to an oversell.
  [0008](0008-reservation-claims-and-retries.md) prevents this with claims.
