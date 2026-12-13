# 0011. Live stock over server-sent events

**Status:** Accepted
**Date:** 2026-12-13

## Context

Everyone on the drop page watches the stock fall. If each browser polled every half second, 5,000 viewers would cause
10,000 requests per second for the same number.

## Decision

- **Server-sent events.** Data flows one way, it is plain HTTP, and browsers reconnect by themselves.
- **One timer per API instance** reads each watched sale from Redis twice a second and shares the result. With 1,000
  viewers of one sale, a test counted 6 stock reads in about three seconds.
- **Only changes are sent**, plus a comment every 15 seconds that keeps proxies from closing the connection.
- **Each send runs on a virtual thread.** A slow phone delays nobody else. While it is busy, updates are skipped, and it
  gets the latest state next.
- **Limits:** 5,000 viewers per instance and 30 minutes per connection.
- **At shutdown the streams are closed first.** Otherwise a graceful stop would wait for them until its timeout.

## Alternatives considered

- **WebSocket:** two-way, which is not needed, with more work for proxies and reconnects.
- **Redis pub/sub on every purchase:** hundreds of messages per second during a rush, for a number that a person can
  only read about twice a second.

## Consequences

- The number on screen can be half a second old. It is only a display: the reserve script decides who gets a pair.
- Browsers allow six HTTP/1.1 connections per host, so many open tabs would block each other. HTTP/2 solves it, but browsers use it only over HTTPS (ADR 0014).
- Nginx must not buffer this path, or updates would arrive late and in lumps.

## Failure modes

- **Redis is unreachable:** updates pause and continue when it is back.
- **The sale is missing from Redis:** `stock` is null, so the page can say "unknown" instead of showing a wrong number.
