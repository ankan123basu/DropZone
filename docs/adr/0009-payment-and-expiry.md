# 0009. One row lock decides between paying and expiring

**Status:** Accepted
**Date:** 2026-12-13

## Context

A buyer has 10 minutes to pay. After that the unit must go back on sale. Three things can go wrong: a retry charges
twice, an order is paid and expired at the same moment, or a crash loses the unit or returns it twice.

## Decision

- **Payment** locks the order row. The same `Idempotency-Key` gets the same payment back, and a different key gets
  `ORDER_ALREADY_PAID`. `payments.order_id` is UNIQUE as a last line of defence.
- **The deadline is checked when paying**, not only by the job. A late job never gives anyone extra time.
- **The expiry job** takes overdue orders with `FOR UPDATE SKIP LOCKED`, so it passes over an order that is being paid
  and several workers can share the work. PAID and EXPIRED can both be reached only from PENDING_PAYMENT.
- **The job does not touch Redis.** It writes an `OrderExpired` outbox event in the same transaction, and a consumer
  releases the unit. The release script remembers released reservations, so a repeated event does nothing.

## Alternatives considered

- **Redis key expiry events:** they are sent at most once, so a disconnected listener would lose units for good.
- **Delayed Kafka messages:** Kafka has no built-in delay.
- **Releasing in Redis directly from the job:** a crash between the two stores would lose or double the unit.
- **Optimistic locking:** also correct, but the loser of the race would need a retry.

## Consequences

- A unit returns up to 30 seconds after its deadline, plus the time the event takes.
- The payment is a mock and runs inside the transaction. A real gateway must not: it would need a PENDING payment
  first, the call outside the transaction, and a webhook for lost replies.

## Failure modes

- **The worker is down:** overdue orders cannot be paid, and their units return when it is back.
- **Redis lost the sale:** there is nothing to return the unit to. The release is logged and skipped.
