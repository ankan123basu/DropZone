# 0008. Claim each reservation once, and retry by kind of failure

**Status:** Accepted
**Date:** 2026-12-13

## Context

When a publish times out, the API cannot know whether Kafka received the event. If it releases the unit and the event
did arrive, the worker creates an order for a unit that someone else can now buy. That is an oversell.

Messages that cannot be processed are a second way to lose or double a unit.

## Decision

**One side wins.** Two atomic Lua scripts decide who owns a reservation:

- The worker *claims* it before creating the order. A released reservation cannot be claimed, so its event is ignored.
- The API *releases* it only while it is unclaimed. If the worker was first, the purchase succeeded after all and the
  buyer gets 202.

**Duplicates do nothing.** The worker checks for an existing order, and `orders.reservation_id` is UNIQUE.

**Retries depend on the failure:**

| Failure | Reaction |
|---|---|
| Postgres or Redis is down | Retry until it is back. Every message would fail, and giving up would cancel accepted purchases |
| Broken JSON, or a row that Postgres rejects | Dead-letter topic at once. A retry cannot help and blocks the messages behind it |
| Anything else | Three attempts, then the dead-letter topic |

**Dead letters return their unit.** Their consumer first saves a CANCELLED order. It takes the reservation's unique
slot, so a late duplicate cannot become a real order, and only then is the unit released.

## What a live test changed

The first version retried every failure three times, and the recovery job published unclaimed reservations every 15
seconds. All tests passed. A live run then met old reservations from users who did not exist. Each one blocked its
partition for 1.5 seconds, and the recovery job kept adding copies of the waiting events, until about 7,900 messages
stood in front of the real orders. Hopeless messages now skip the retries, and the recovery job publishes a reservation
at most once a minute.

## Alternatives considered

- **Never releasing after a timeout:** safe, but every Kafka problem would hold units until the recovery job runs.
- **Claiming in Postgres:** durable, but the API would need Postgres on the purchase path.
- **Non-blocking retry topics:** keep good messages moving during retries, at the cost of more topics and lost
  ordering.

## Consequences

- A claim happens just before the order is saved, so for a moment the unit is neither in flight nor an order.
  Reconciliation must allow for that.

## Failure modes

- **The worker crashes between claim and commit:** Kafka delivers the event again and a repeated claim is allowed.
- **Two requests with one key overlap, and the first fails to publish:** the second may have answered 202 for a unit
  that is then released. No oversell, but that buyer must try again. It needs a parallel retry during a Kafka failure.
- **A worker is killed:** Kafka waits up to 45 seconds before it gives that worker's partitions to another one. Orders
  are late but not lost. A normal shutdown hands them over at once.
