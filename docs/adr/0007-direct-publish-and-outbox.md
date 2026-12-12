# 0007. Publish directly on the hot path, use an outbox for database changes

**Status:** Accepted
**Date:** 2026-12-13

## Context

Two kinds of events go to Kafka. `ReservationCreated` follows a change in Redis, during a purchase. `OrderCreated` and
later order events follow a change in Postgres, in the worker. Neither store can commit together with Kafka.

## Decision

**Purchases publish directly.** The API reserves in Redis, sends the event and waits for Kafka's acknowledgement before
it answers 202. If that fails, it releases the unit and answers 503.

**Order changes use a transactional outbox.** The order and its event are saved in one Postgres transaction. A relay in
the worker sends unpublished events twice a second and marks them as published.

The outbox is not used for purchases because it would put a Postgres write into every one of them. The purchase path
exists to avoid exactly that.

## Alternatives considered

- **Outbox everywhere:** simpler to reason about, but Postgres becomes the bottleneck of the spike.
- **Publishing from the worker after the commit:** a crash between the two loses the event.
- **Change data capture with Debezium:** no polling and no relay code, but another system to run.

## Consequences

- The relay delivers at least once, so every consumer must ignore duplicates.
- `FOR UPDATE SKIP LOCKED` lets several relays run together without sending the same rows.
- With several relays, or after a failed send, events of one order can arrive out of order. Consumers must not rely on
  the order of events.

## Failure modes

| Failure | Result |
|---|---|
| Crash after reserving, before publishing | The recovery job publishes the reservation after a minute |
| Kafka is down during a purchase | Unit released, 503, safe to retry with the same key |
| Kafka is down for the relay | Events wait in Postgres and are sent later |
| The relay crashes after sending, before its commit | The events are sent again, and consumers ignore them |
