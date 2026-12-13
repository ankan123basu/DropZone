# 0010. A waiting room that admits users, not tokens

**Status:** Accepted
**Date:** 2026-12-13

## Context

Without a queue, the fastest connection wins and all buyers hit the purchase endpoint in the same second. The spec asks
for a queue in Redis and an admission token with a 2-minute lifetime.

## Decision

- **The queue** is a sorted set per sale, scored by Redis's clock in microseconds. Joining again keeps the place. It
  opens with the warm-up, one minute before the sale.
- **Admission belongs to the logged-in user.** The worker moves the next 100 users per second into an `admitted` set
  with an end time, and the reserve script checks that set together with the stock. There is no separate token to send,
  store or hand to a friend.
- **The rate does not depend on the number of workers.** A short-lived marker in Redis allows one batch per interval.
- **The queue stops while stock is zero** and moves again when an unpaid order returns its unit.

## Alternatives considered

- **One `admit:` key per user:** simple, but it cannot share a cluster slot with the sale unless it is renamed, and
  counting the admitted users would need a scan.
- **A signed token (JWT):** needs no lookup, but can be shared, and the reserve script would have to trust the API.
- **Checking admission in Java before the script:** the admission could end between the check and the purchase.

## Consequences

- Buying now takes two steps, so load tests that measure the rush must send their buyers through the queue first.
- Clients poll for their place. One poll is one Redis script of a few microseconds.

## Failure modes

- **Every worker is down:** the queue stands still. Places are kept, and admitted users can still buy.
- **A user is admitted but walks away:** the admission ends after 2 minutes. It never held any stock.
- **Someone queues with several accounts:** not prevented. It would need verified identities.
