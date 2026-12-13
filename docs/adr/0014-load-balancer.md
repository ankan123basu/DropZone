# 0014. Several API instances behind Nginx

**Status:** Accepted
**Date:** 2026-12-13

## Context

One API instance is a limit on speed and a single point of failure. The API keeps no state of its own, so any instance
can answer any request.

## Decision

- **Nginx sends each request to the instance with the fewest open ones.** It looks the instances up in Docker's DNS every
  few seconds, so new ones join without a restart.
- **Purchases are not repeated by Nginx.** If an instance dies while it handles one, the client gets a 502 and retries
  with the same idempotency key. Only the client knows that both attempts are the same purchase.
- **The caller's address comes from the right end of `X-Forwarded-For`.** Nginx appends the address that it sees, and
  private addresses are skipped. Whatever a client writes there itself stands further left and is ignored.
- **`/actuator` is not forwarded**, and incoming trace headers are removed.
- **Live stock is not buffered**, or the small updates would arrive late.

## Alternatives considered

- **Sticky sessions:** useful only if an instance remembered its users.
- **Caddy here as well:** planned for HTTPS in production. Nginx is the more common load balancer, and it can limit the
  polling of the waiting room.

## Consequences

- Browsers open at most six HTTP/1.1 connections to one host, and each open drop page uses one for live stock. HTTP/2
  removes the limit but needs HTTPS, so it comes with the production setup.
- In this setup a caller on the same private network can choose its address. The load tests depend on that. Ports are
  open to this machine only.

## Failure modes

- **An API instance crashes:** tested during a spike of 2,000 requests per second. Five requests had to be retried, and
  exactly 1,000 orders were created for 1,000 pairs.
- **Nginx crashes:** the site is down until it restarts. A real deployment needs a second one or a managed balancer.
