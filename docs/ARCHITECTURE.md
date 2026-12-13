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

`scripts/chaos.ps1` kills one component in the middle of a sale, without warning, and starts it again 15 seconds later.
Meanwhile 1,200 buyers try to get 1,000 pairs. Each test passes only if exactly 1,000 pairs are sold and paid, no buyer
gets an unexpected answer, and the [stock check](adr/0015-reconciliation.md) is balanced.

```powershell
.\scripts\chaos.ps1 -Kill all
```

| Killed | What buyers notice | Why nothing is lost |
|---|---|---|
| Kafka | Purchases fail and the website retries them | A purchase is confirmed only after Kafka has stored it. Otherwise its unit goes back on sale |
| Redis | Everything stops until it is back | Redis writes each change to its log file before it answers, and reads the file when it starts |
| Worker | The queue stands still and new orders appear late | Kafka keeps the messages and delivers unfinished ones again. Duplicates do nothing |
| API instance | Very little | Nginx uses the others. Interrupted requests are repeated with the same idempotency key |
| PostgreSQL | Orders and payments wait | Buying does not need Postgres. The worker tries again until it is back |

Other failures, covered by automated tests or tried by hand in Phase 4:

| Failure | What happens |
|---|---|
| The API crashes after reserving | The recovery job publishes the reservation after a minute |
| An event can never become an order | It goes to the dead-letter topic and its unit goes back on sale |
| Redis loses the data of an open sale | Purchases are refused and the stock check raises an alarm. An admin starts the drop over |

**A known limit:** Redis writes its log file to the disk once per second. If the whole machine loses power, the last
second of reservations can be missing while their orders exist. The stock check would report it. Writing to the disk on
every change prevents that but makes each purchase slower.
