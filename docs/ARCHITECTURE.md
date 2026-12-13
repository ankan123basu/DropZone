# Architecture

How DropZone is built, and why it neither oversells nor loses a purchase. The reasons behind each choice are in the
[decision records](adr/README.md).

## The system

```mermaid
flowchart TB
    B[Browser] --> N[Nginx]
    N --> F[Website]
    N --> A["API x3"]

    A -- "reserve, queue, rate limits" --> R[(Redis)]
    A -- "orders, payments" --> P[(PostgreSQL)]
    A -- "reservations.created" --> K[[Kafka]]

    K --> W[Worker]
    W -- "create and expire orders" --> P
    W -- "admit buyers, return stock" --> R
    W -- "orders.events" --> K

    M[Prometheus and Grafana] -. metrics .-> A
    M -. metrics .-> W
```

One backend image runs in two roles, selected by `APP_ROLE`:

| Role | Does |
|---|---|
| `api` | Serves HTTP, reserves stock in Redis, publishes reservations, streams live stock |
| `worker` | Creates orders, sends outbox events, and runs all scheduled jobs |
| `all` | Both in one process, for local development |

The API can be scaled for a spike while orders are written at a steady pace. Several workers can run at once too: Kafka
shares the messages out, and the jobs lock their rows or are safe to repeat.

**Who owns the truth:** Redis decides whether a pair can be sold. PostgreSQL decides whether an order exists and is paid.
Kafka carries the decision from the first to the second.

## 1. Waiting room

```mermaid
sequenceDiagram
    actor U as Buyer
    participant A as API
    participant R as Redis
    participant W as Worker

    U->>A: POST /sales/{id}/queue
    A->>R: add to the queue, read the position
    loop every second
        W->>R: admit the next 100 buyers
        U->>A: GET /sales/{id}/queue/status
    end
    A-->>U: ADMITTED for 2 minutes
```

A crowd that arrives at once becomes 100 buyers per second. Admission belongs to the account, so it cannot be passed on.
See [ADR 0010](adr/0010-waiting-room.md).

## 2. Purchase

This path uses Redis and Kafka only, so a spike of buyers cannot exhaust the database.

```mermaid
sequenceDiagram
    actor U as Buyer
    participant A as API
    participant R as Redis
    participant K as Kafka
    participant W as Worker
    participant P as PostgreSQL

    U->>A: POST /sales/{id}/purchase (Idempotency-Key)
    A->>R: rate limits
    A->>R: reserve_stock.lua
    alt rejected
        R-->>A: SOLD_OUT, LIMIT_REACHED, NOT_ADMITTED or SALE_NOT_ACTIVE
        A-->>U: Problem Details error
    else reserved
        R-->>A: reservation ID
        A->>K: ReservationCreated
        alt Kafka does not confirm
            A->>R: release_stock.lua, only if unclaimed
            A-->>U: 503, safe to retry with the same key
        else confirmed
            A-->>U: 202 Accepted
            K->>W: ReservationCreated
            W->>R: claim_reservation.lua
            W->>P: order and outbox event in one transaction
        end
    end
```

1. **The script is atomic.** Redis runs it from start to finish with nothing in between. It checks the sale window, the
   limit, the stock and the admission, then takes one unit. Two buyers can never get the same one.
   [ADR 0002](adr/0002-atomic-reservation-in-redis-lua.md)
2. **A retry is safe.** The same `Idempotency-Key` returns the same reservation.
   [ADR 0003](adr/0003-idempotency-and-lost-replies.md)
3. **Claim or release, never both.** If Kafka does not confirm in time, the event may still have arrived. Whoever
   reaches Redis first wins: the worker creates the order, or the API puts the unit back on sale.
   [ADR 0008](adr/0008-reservation-claims-and-retries.md)

## 3. Payment and expiry

```mermaid
stateDiagram-v2
    [*] --> PENDING_PAYMENT: worker creates the order
    PENDING_PAYMENT --> PAID: buyer pays
    PENDING_PAYMENT --> EXPIRED: not paid within 10 minutes
    [*] --> CANCELLED: event could not be processed
    PAID --> [*]
    EXPIRED --> [*]: unit goes back on sale
    CANCELLED --> [*]: unit goes back on sale
```

Paying and expiring lock the same row, so an order can never be both. See [ADR 0009](adr/0009-payment-and-expiry.md).

## 4. Events after a database change

An order and its event must both be saved, or neither. PostgreSQL and Kafka have no common transaction, so the event is
first saved as a row in the same transaction as the order. This is the transactional outbox. Here an unpaid order returns
its unit:

```mermaid
sequenceDiagram
    participant J as Expiry job
    participant P as PostgreSQL
    participant O as Outbox relay
    participant K as Kafka
    participant C as Release consumer
    participant R as Redis

    J->>P: order EXPIRED and OrderExpired event, one transaction
    O->>P: read unsent events
    O->>K: OrderExpired
    O->>P: mark as sent
    K->>C: OrderExpired
    C->>R: release_stock.lua, at most once per reservation
```

A crash between sending and marking sends the event twice. The release script remembers released reservations and
ignores the second one. See [ADR 0007](adr/0007-direct-publish-and-outbox.md).

## What guarantees what

| Promise | Kept by |
|---|---|
| Never oversell | One atomic Lua script takes the unit. Claim and release exclude each other |
| One pair per person | The same script counts pairs per buyer |
| A retry never buys twice | Idempotency key in Redis, and `UNIQUE (reservation_id)` in PostgreSQL |
| A retry never pays twice | Row lock, `UNIQUE (order_id)` and `UNIQUE (idempotency_key)` on payments |
| An accepted purchase becomes an order | 202 only after Kafka has confirmed. Offsets are committed after the work is done |
| An unpaid unit returns exactly once | Outbox event, and a set of released reservations |
| Mistakes are noticed | The stock check compares Redis and PostgreSQL every minute |

## Data

```mermaid
erDiagram
    products ||--o{ sales : "is sold in"
    sales ||--o{ orders : has
    users ||--o{ orders : places
    orders ||--o| payments : "is paid by"

    sales {
        uuid id PK
        int total_stock
        int per_user_limit
        timestamptz starts_at
        timestamptz ends_at
    }
    orders {
        uuid id PK
        uuid reservation_id UK
        bigint amount_paise
        varchar status
    }
    payments {
        uuid id PK
        uuid order_id UK
        varchar idempotency_key UK
    }
    outbox_events {
        uuid id PK
        varchar event_type
        jsonb payload
        timestamptz published_at
    }
```

**Redis keys.** The braces keep all keys of one sale on the same node of a Redis Cluster, which the scripts need.

| Key | Content |
|---|---|
| `sale:{id}:config` | Start, end and limit per person |
| `sale:{id}:stock` | Units left |
| `sale:{id}:user:{userId}` | Units this buyer has |
| `sale:{id}:idem:{userId}:{key}` | Reservation made with this idempotency key, for 24 hours |
| `sale:{id}:inflight` | Reservations that no worker has claimed yet |
| `sale:{id}:released` | Reservations whose unit went back on sale |
| `sale:{id}:queue`, `sale:{id}:admitted` | Waiting room |
| `rl:*` | Rate limits |

**Kafka topics.** `reservations.created` (6 partitions, key: reservation) and `orders.events` (6 partitions, key: order).
Each has a dead-letter topic ending in `.DLT`.

## Watching it run

- **Grafana** shows the crowd: attempts by result, stock, response times, and work waiting for the worker.
- **Jaeger** shows one purchase: every step from the HTTP request to the last Kafka event.
- **Logs** are JSON in Docker. Search for the `X-Request-Id` of a response to find its lines in every service.

![Trace of one purchase](images/trace.png)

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

Other failures, covered by automated tests:

| Failure | What happens |
|---|---|
| The API crashes after reserving | The recovery job publishes the reservation after a minute |
| An event can never become an order | It goes to the dead-letter topic and its unit goes back on sale |
| Redis loses the data of an open sale | Purchases are refused and the stock check raises an alarm. An admin starts the drop over |

**A known limit:** Redis writes its log file to the disk once per second. If the whole machine loses power, the last
second of reservations can be missing while their orders exist. The stock check would report it. Writing to the disk on
every change prevents that but makes each purchase slower.
