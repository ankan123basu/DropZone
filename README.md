# DropZone

[![CI](https://github.com/ankan123basu/DropZone/actions/workflows/ci.yml/badge.svg)](https://github.com/ankan123basu/DropZone/actions/workflows/ci.yml)
![Line coverage: 95%](https://img.shields.io/badge/line_coverage-95%25-brightgreen)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue)](LICENSE)

A flash-sale system that sells limited stock to thousands of simultaneous buyers without ever selling a pair twice.

![A buyer waits in line, buys and pays, while the live dashboard shows 1,000 pairs selling out](docs/images/demo.gif)

*Left: one buyer. Right: the live dashboard. 1,500 simulated buyers compete for 1,000 pairs. The wait before the opening
is shortened.*

## The problem

A limited sneaker drop goes live and thousands of people press Buy in the same second.
The system must never sell more than it has, never charge twice when a client retries,
and recover cleanly when a component fails mid-sale.

## Results

**The same rush, with and without the design.** 500 buyers press Buy at the same moment, twice each, for 100 pairs.
Three runs each:

| Endpoint | Pairs sold | Oversold |
|---|---|---|
| Naive: count the orders, then insert | 139 to 184 | **39 to 84** |
| DropZone: one atomic Redis script | exactly 100 | **0** |

The naive endpoint returned no errors. Every extra buyer was told that the purchase succeeded.

**Under load**, with three API instances behind Nginx:

| Test | Orders | Oversold | Errors | p99 |
|---|---|---|---|---|
| 2,000 purchase attempts per second, three runs | 1,000 of 1,000 | **0** | 0 | 24 to 95 ms |
| The same, and one API instance is killed | 1,000 of 1,000 | **0** | 0 | 779 ms |
| 3,500 per second, more than it can handle | 1,500 of 1,500 | **0** | 0 | 539 ms |

The limit was about 3,100 attempts per second. Everything, including the load generator, ran on one laptop (Core
i5-1240P, 16 GB), with two CPU cores per API instance. Most attempts are rejections, as in a real drop. All conditions
and commands are in the [load test report](docs/LOAD_TEST_REPORT.md).

![Grafana during two spikes](load-tests/results/grafana-spike-2000.png)

## Architecture

```mermaid
flowchart LR
    C[Buyers] -->|"(1) wait, then buy"| N[Nginx]
    N --> A[API x3]
    A -->|"(2) reserve, atomic"| R[(Redis)]
    A -->|"(3) publish"| K[[Kafka]]
    K -->|"(4) consume"| W[Worker]
    W -->|"(4) order and event, one transaction"| P[(PostgreSQL)]
    P -->|outbox| K
    W -->|"(5) return unpaid stock"| R
```

1. The buyer waits in line. 100 buyers are let in per second.
2. **Buy:** a Lua script in Redis checks everything and takes one pair, in a single step.
3. The API sends the reservation to Kafka and answers "accepted" only once Kafka has confirmed it.
4. A worker turns the reservation into an order in PostgreSQL.
5. The buyer has 10 minutes to pay. After that the pair goes back on sale.

The purchase itself never touches PostgreSQL, so a spike cannot overload it. All flows, with diagrams, are in
[Architecture](docs/ARCHITECTURE.md).

## Key design decisions

| Decision | Why |
|---|---|
| [Atomic Lua script](docs/adr/0002-atomic-reservation-in-redis-lua.md) | Check and decrement cannot be separated, so two buyers never get the same pair |
| [Idempotency keys](docs/adr/0003-idempotency-and-lost-replies.md) | A retry after a lost reply returns the first result instead of buying again |
| [Direct publish and outbox](docs/adr/0007-direct-publish-and-outbox.md) | Purchases stay fast, and an order and its event are saved together or not at all |
| [Claim before creating an order](docs/adr/0008-reservation-claims-and-retries.md) | Kafka may deliver twice or late. A duplicate does nothing, and a released pair cannot become an order |
| [Waiting room](docs/adr/0010-waiting-room.md) | Turns a sudden crowd into a steady flow, first come, first served |
| [Stock check](docs/adr/0015-reconciliation.md) | Compares Redis and PostgreSQL every minute, because a silent mistake is the worst kind |

There are [15 decision records](docs/adr/README.md), each with the alternatives and what can go wrong.

## When something breaks

One command kills each component in turn, in the middle of a sale with 1,200 buyers. Every time, exactly 1,000 of 1,000
pairs were sold and paid.

```powershell
.\scripts\chaos.ps1 -Kill all
```

| Killed for 15 seconds | What happens |
|---|---|
| Kafka | Unconfirmed pairs go back on sale, and the website retries with the same key |
| Redis | Buying stops, then continues with the same stock |
| Worker | Kafka keeps the messages until it is back |
| One API instance | The others take over |
| PostgreSQL | Buying continues, and orders are written afterwards |

Why nothing is lost, and one known limit, are in [Failure scenarios](docs/ARCHITECTURE.md#failure-scenarios).

## Tech stack

| Layer | Choice |
|---|---|
| Backend | Java 21, Spring Boot, Maven |
| Data | PostgreSQL 16, Flyway, Redis 7 with Lua scripts |
| Messaging | Apache Kafka (KRaft) |
| Security | Spring Security, JWT, Bucket4j rate limiting |
| Observability | Micrometer, Prometheus, Grafana, OpenTelemetry, Jaeger |
| Testing | JUnit 5, Testcontainers, k6 |
| Frontend | React, Vite, TypeScript, Tailwind CSS, three.js |
| Infrastructure | Docker Compose, Nginx, GitHub Actions |

## Run locally

You only need Docker. From the repo root, in PowerShell:

```powershell
Copy-Item .env.example .env
docker compose --env-file .env -f infra/docker-compose.yml -f infra/docker-compose.app.yml up -d --build --wait
```

This starts three API instances, a worker, Nginx, the website and all monitoring, in about 4 GB of memory. The first
build downloads a lot and takes several minutes. To stop everything, use the second command with `down` instead of
`up -d --build --wait`.

| What | Where |
|---|---|
| Website | http://localhost:8088 |
| Grafana | http://localhost:3001 |
| Jaeger (traces) | http://localhost:16686 |
| Kafka UI | http://localhost:8090 |

Log in as `user@dropzone.local` (password `local-user`) to buy, or as `admin@dropzone.local` (password `local-admin`) to
create drops and open the live dashboard.

**See it under load.** Open http://localhost:8088/ops as admin, then send in 1,500 buyers for 1,000 pairs:

```powershell
docker run --rm --network dropzone_default -v "${PWD}/load-tests:/load-tests" -e BASE_URL=http://nginx -e BUYERS=1500 -e STOCK=1000 grafana/k6:2.4.0 run /load-tests/scripts/waiting-room.js
```

### Develop

To change the code, run only the infrastructure in Docker. You need JDK 21 and Node 22.18, or newer:

```powershell
docker compose --env-file .env -f infra/docker-compose.yml up -d --wait
cd backend; .\mvnw.cmd spring-boot:run
```

```powershell
cd frontend; npm install; npm run dev
```

The website is then at http://localhost:5173, and the API docs are at http://localhost:8081/swagger-ui.html.

## Testing

```powershell
cd backend; .\mvnw.cmd verify
```

The tests need only Docker and a JDK. They start real PostgreSQL, Redis and Kafka containers with Testcontainers, because
mocks would hide the bugs that matter here.

| What is tested | How |
|---|---|
| Overselling | 1,000 parallel attempts for 100 pairs give exactly 100 orders |
| Retries | The same key sent 10 times gives one reservation and one order |
| Duplicates and crashes | Events delivered twice, failed publishes, a relay that stops before its commit |
| Expiry | An unpaid pair returns to the stock exactly once |
| Load and speed | [k6 scripts](load-tests/scripts) with saved [results](load-tests/results) |
| Failures during a sale | [`scripts/chaos.ps1`](scripts/chaos.ps1) |

There are 144 backend tests. They cover 95% of the lines, and CI fails below 70% in the core packages. Every push runs
all of them. On `main`, GitHub Actions then builds the Docker images for Intel/AMD and ARM.

## Project structure

```
flash-sale/
├── backend/        Spring Boot service; one image runs as either api or worker
├── frontend/       React app
├── infra/          Docker Compose files; Nginx, Prometheus and Grafana config
├── load-tests/     k6 scripts and saved results
├── scripts/        Crash tests
├── docs/           Architecture, API, progress, decision records and images
└── .github/        CI/CD workflows
```

## At real scale

What I would do next if this had to serve a real drop:

- **Spread one hot sale over several Redis nodes.** Every buyer of a drop uses the same key. Splitting its stock into
  parts removes that limit, but the last pairs then need care.
- **Replicate Redis and Kafka.** Here each runs once. Losing the machine can lose the last second of reservations.
- **Connect a real payment gateway,** with a pending state and webhooks, because its answer can take seconds.
- **Run on Kubernetes,** scale the API before the drop starts and not during it, and warm up new instances first.
- **Serve several regions,** with the stock of a drop assigned to one of them.
- **Keep bots out.** Limits per account and IP address slow them down but do not stop them.

## Documentation

- [Progress](docs/PROGRESS.md)
- [Architecture](docs/ARCHITECTURE.md)
- [API](docs/API.md)
- [Load test report](docs/LOAD_TEST_REPORT.md)
- [Architecture decision records](docs/adr/README.md)

## License

[MIT](LICENSE)

The 3D shoe is [Materials Variants Shoe](https://github.com/KhronosGroup/glTF-Sample-Assets/tree/main/Models/MaterialsVariantsShoe)
by Shopify, compressed for this site, under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
