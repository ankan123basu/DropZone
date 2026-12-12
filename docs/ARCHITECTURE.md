# Architecture

> This describes the intended design. Sections are updated as each phase is built;
> see [PROGRESS.md](PROGRESS.md) for what exists today.

## Roles

One backend image runs in two roles, selected by `APP_ROLE`:

- **api**: serves HTTP, reserves stock in Redis and publishes reservation events.
- **worker**: runs the Kafka consumers, outbox relay, expiry job and reconciliation job.

Keeping them separate lets the API scale for spikes while order processing proceeds at its own pace.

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
    A->>R: rate limit and admission token check
    A->>R: reserve_stock.lua (atomic)
    alt rejected
        R-->>A: SOLD_OUT, LIMIT_REACHED or SALE_NOT_ACTIVE
        A-->>U: Problem Details error
    else reserved
        R-->>A: reservationId
        A->>K: ReservationCreated
        alt publish fails
            A->>R: release_stock.lua (compensate)
            A-->>U: 503
        else acknowledged
            A-->>U: 202 Accepted, PENDING
            K->>W: ReservationCreated
            W->>P: order + outbox row (one transaction)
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

## Failure scenarios

Added in Phase 8, together with the chaos scripts that verify them.
