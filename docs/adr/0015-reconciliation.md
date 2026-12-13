# 0015. Checking that stock and orders add up

**Status:** Accepted
**Date:** 2026-12-13

## Context

Stock lives in Redis and orders live in Postgres, with Kafka in between. Every step is designed so that no unit is lost
or sold twice. A mistake in that design would stay invisible until a customer without shoes complains.

## Decision

For each sale this must hold:

```
total stock = stock in Redis + reservations in flight + orders that are unpaid or paid
```

- **The worker checks it every minute**, sets `dropzone_reconciliation_mismatch` and writes an `ALERT` to the log. Admins
  can run the same check with `GET /api/admin/reconciliation`.
- **One good look is enough.** The stores cannot be read at the same instant, and a claimed unit is in neither until its
  order is saved (ADR 0008). A single look during a rush is therefore often wrong. A real error stays, so the check looks
  up to five times within a second, and one look that adds up clears the sale.
- **Postgres is read first.** In the other order, an order saved between the two reads would be counted twice, and that
  looks like an oversell.
- **An alarm needs two runs in a row.** After a crash, units can be missing until Kafka delivers the messages again.
- **The direction matters.** Too many units means overselling. Too few means lost sales, but no harmed buyer.
- **It never repairs anything.** An automatic correction based on a wrong reading could itself cause an oversell.

## Alternatives considered

- **Comparing at one exact instant:** would need to stop the sale.
- **Storing the result in a table:** the API could show it without checking, but it would be up to a minute old.

## Consequences

- Redis keeps a sale's data for 24 hours after its end, so older sales are not checked.
- `dropzone_reconciliation_last_run_seconds` shows when the check last finished. Without it, a broken check would look
  like good news.

## What it found

- **Real overselling, on its first run.** Six drops from the first day had 139 to 184 units too many: the load tests of
  the deliberately broken naive endpoint.
- **A slow query.** In the first crash test of the worker, 2 of 1,000 units were missing for more than a minute, which
  raised an alarm. They were not lost. Postgres was so busy that orders were saved at 9 per second, because `orders` had
  no index on `user_id` and waiting buyers kept asking for their orders. See the
  [load test report](../LOAD_TEST_REPORT.md#6-crashes-in-the-middle-of-a-sale).

## Failure modes

- **Redis or Postgres is down:** the check fails, an error is logged, and the time since the last run grows.
- **Two errors cancel out:** one lost unit and one sold twice would look balanced. The tests of each step cover that.
- **Redis loses the data of an open sale:** reported as `NOT_IN_REDIS`. Purchases are refused and nothing is oversold.
