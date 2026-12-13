# Architecture

> This describes the intended design. Sections are updated as each phase is built;
> see [PROGRESS.md](PROGRESS.md) for what exists today.

## Roles

One backend image runs in two roles, selected by `APP_ROLE`:

- **api**: serves HTTP, reserves stock in Redis and publishes reservation events.
- **worker**: runs the Kafka consumers, outbox relay and scheduled jobs.
- **all**: both in one process, for local development.

Keeping them separate lets the API scale for spikes while order processing proceeds at its own pace.

## Waiting room

```mermaid
sequenceDiagram
    actor U as User
    participant A as API
    participant R as Redis
    participant W as Worker

    U->>A: POST /sales/{id}/queue
    A->>R: add to the queue, read the position
    loop every second
        W->>R: move the next 100 users to "admitted"
        U->>A: GET /sales/{id}/queue/status
    end
    A-->>U: ADMITTED for 2 minutes
```

## Purchase flow

```mermaid
sequenceDiagram
    actor U as User
    participant A as API
    participant R as Redis
    participant K as Kafka
    participant W as Worker
    participant P as PostgreSQL

    U->>A: POST /sales/{id}/purchase (Idempotency-Key)
    A->>R: rate limit check
    A->>R: reserve_stock.lua (atomic, includes the admission)
    alt rejected
        R-->>A: SOLD_OUT, LIMIT_REACHED, NOT_ADMITTED or SALE_NOT_ACTIVE
        A-->>U: Problem Details error
    else reserved
        R-->>A: reservationId
        A->>K: ReservationCreated
        alt publish fails
            A->>R: release_stock.lua (only if unclaimed)
            A-->>U: 503
        else acknowledged
            A-->>U: 202 Accepted, PENDING
            K->>W: ReservationCreated
            W->>R: claim_reservation.lua
            W->>P: order + outbox row (one transaction)
            W->>K: OrderCreated (outbox relay)
        end
    end
```

## Order lifecycle

```mermaid
stateDiagram-v2
    [*] --> PENDING_PAYMENT: reservation consumed
    PENDING_PAYMENT --> PAID: payment succeeds
    PENDING_PAYMENT --> EXPIRED: not paid within RESERVATION_TTL
    PENDING_PAYMENT --> CANCELLED
    PAID --> [*]
    EXPIRED --> [*]: stock released to Redis
    CANCELLED --> [*]
```

Paying and expiring lock the same row, so an order can never be both. An expired order returns its unit through an
`OrderExpired` event. See [ADR 0009](adr/0009-payment-and-expiry.md).

## Watching it run

- **Grafana** shows the crowd: attempts by result, stock, response times, and work waiting for the worker.
- **Jaeger** shows one purchase: every step from the HTTP request to the last Kafka event.
- **Logs** are JSON in Docker. Search for the `X-Request-Id` of a response to find its lines in every service.

The reasons are in [ADR 0013](adr/0013-observability.md).

## Failure scenarios

Verified by hand in Phase 4. Phase 8 turns these into scripts. Measurements are in the
[load test report](LOAD_TEST_REPORT.md#3-failures-during-the-rush).

| Failure | What happens |
|---|---|
| The worker is down | Admitted users can still buy, and their orders are created when it returns. The queue stands still |
| Kafka is down | Purchases get 503 and their units go back on sale. Nothing is lost |
| Kafka dies after accepting events | It keeps them on disk, and the worker continues after the restart |
| An API instance crashes | Nginx uses the others. Clients repeat the interrupted requests with the same key |
| The API crashes after reserving | The recovery job publishes the reservation after a minute |
| An event can never become an order | It goes to the dead-letter topic and its unit goes back on sale |
