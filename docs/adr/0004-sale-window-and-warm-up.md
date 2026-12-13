# 0004. Redis's clock opens the sale, and lost stock is never reloaded

**Status:** Accepted
**Date:** 2026-12-12

## Context

A sale must open and close at the same instant on every app instance. Its stock must be in Redis before that, and
loading it at the wrong time would put sold units back on sale.

## Decision

- Warm-up stores the start and end times in Redis, and the reserve script compares them with Redis's own clock.
  This replaces the planned `sale:{id}:status` key.
- A job loads each sale one minute before its start. A Lua script loads it only if it is not already there.
- The job only loads sales that are still SCHEDULED in Postgres. If the data of a LIVE sale disappears from Redis,
  purchases are refused and the stock is **not** reloaded.

## Alternatives considered

- **A status key that a job switches to LIVE:** the sale would open late whenever the job runs late, and a stopped job
  would leave it open past its end.
- **Reloading a lost sale at full stock:** sells every unit a second time.
- **Reloading total stock minus the orders in Postgres:** better, but it misses reservations whose orders are not
  written yet. The stock check reports the sale instead (ADR 0015), and an admin can start the drop over.

## Consequences

- The job's timing affects only the status shown to users, not whether a purchase is allowed.
- Changing a sale's times or stock after warm-up has no effect. There is no edit endpoint, so this cannot happen today.

## Failure modes

- **Redis loses its data mid-sale:** the sale stops instead of overselling. Append-only persistence limits the loss
  on a restart to about one second of writes.
- **Redis loses its data in the moment after the start, before the job marks the sale LIVE:** the sale is reloaded at
  full stock. The window is one job interval, one second by default.
