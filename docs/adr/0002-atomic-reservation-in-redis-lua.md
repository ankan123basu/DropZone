# 0002. Reserve stock with one atomic Redis Lua script

**Status:** Accepted
**Date:** 2026-12-12

## Context

Checking stock and then reducing it are two steps. When thousands of buyers do this at once, many pass the check
before anyone reduces the stock. The naive endpoint shows the result: 139 to 184 sales from a stock of 100.

## Decision

`reserve_stock.lua` does every check and the decrement in one script. Redis runs a script from start to finish
without running anything else, so no other buyer can act between the check and the decrement.

The purchase path does not use Postgres at all. Every key of a sale contains `{saleId}`, a Redis Cluster hash tag
that keeps them on one node, which multi-key scripts require.

## Alternatives considered

- **`SELECT ... FOR UPDATE` in Postgres:** correct, but every buyer queues for one row lock while holding a
  database connection.
- **Conditional `UPDATE ... SET stock = stock - 1 WHERE stock > 0`:** correct and simple, and a good choice at lower
  traffic. It still contends for one row, and the limit and idempotency checks need further statements.
- **`DECR`, then `INCR` again if the result is negative:** atomic for stock alone, but not together with the per-user
  limit and the idempotency key.
- **A distributed lock:** several round trips per purchase, and the lock can expire while its holder is still working.

## Consequences

- One network round trip per purchase attempt.
- Redis is the authority on live stock, while Postgres is the authority on orders. They can drift apart after a
  failure, which is why reconciliation exists.
- A single sale cannot be spread over several Redis nodes. Very hot sales would need their stock split into shards.

## Failure modes

- **Redis is down:** purchases return 503. Nothing is sold.
- **Redis fails over to a replica:** replication is asynchronous, so the last few reservations can be lost and their
  units sold again. Orders in Postgres reveal this through reconciliation.
- **The app crashes after reserving:** see [0003](0003-idempotency-and-lost-replies.md).
