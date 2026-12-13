# DropZone

[![CI](https://github.com/ankan123basu/DropZone/actions/workflows/ci.yml/badge.svg)](https://github.com/ankan123basu/DropZone/actions/workflows/ci.yml)

A flash-sale backend designed to sell limited stock to thousands of simultaneous buyers without overselling.

> **Status: in development.** The whole journey works in the browser, from the waiting room to a paid order. It runs on
> three API instances with monitoring, and survives crashes in the middle of a sale. The final docs are still to come.
> See [docs/PROGRESS.md](docs/PROGRESS.md) for what works today.

## The problem

A limited sneaker drop goes live and thousands of people press Buy in the same second.
The system must never sell more than it has, never charge twice when a client retries,
and recover cleanly when a component fails mid-sale.

## Architecture

```mermaid
flowchart LR
    C[Client] --> N[Nginx]
    N --> A[API x3]
    A -->|atomic reserve, Lua| R[(Redis)]
    A -->|ReservationCreated| K[[Kafka]]
    K --> W[Worker]
    W -->|order + outbox row, one transaction| P[(PostgreSQL)]
    P -->|outbox relay| K
    W -->|release expired stock| R
```

The purchase path touches only Redis and Kafka, and orders are written to PostgreSQL asynchronously.
The flows are described in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Tech stack

| Layer | Choice |
|---|---|
| Backend | Java 21, Spring Boot, Maven |
| Data | PostgreSQL 16, Flyway, Redis 7 with Lua scripts |
| Messaging | Apache Kafka (KRaft) |
| Security | Spring Security, JWT, Bucket4j rate limiting |
| Observability | Micrometer, Prometheus, Grafana, OpenTelemetry, Jaeger |
| Testing | JUnit 5, Testcontainers, k6 |
| Frontend | React, Vite, TypeScript, Tailwind CSS |
| Infrastructure | Docker Compose, Nginx, GitHub Actions |

## Run locally

You need Docker and JDK 21 or newer. From the repo root, in PowerShell:

```powershell
Copy-Item .env.example .env
docker compose --env-file .env -f infra/docker-compose.yml up -d --wait
cd backend; .\mvnw.cmd spring-boot:run
```

Then start the website in a second terminal. It needs Node 22.18 or newer:

```powershell
cd frontend; npm install; npm run dev
```

| What | Where |
|---|---|
| Website | http://localhost:5173 |
| API docs (Swagger) | http://localhost:8081/swagger-ui.html |
| Health | http://localhost:8081/actuator/health |
| Kafka UI | http://localhost:8090 |
| Grafana | http://localhost:3001 |
| Jaeger | http://localhost:16686 |

The dev profile creates `admin@dropzone.local` (password `local-admin`) and `user@dropzone.local` (password
`local-user`). Log in through Swagger, then paste the token into **Authorize**.

### Run the complete system

Three API instances, a worker, Nginx, the website and all monitoring, with only Docker needed. Create `.env` first if
you have not done so above:

```powershell
docker compose --env-file .env -f infra/docker-compose.yml -f infra/docker-compose.app.yml up -d --build --wait
```

The website is then at http://localhost:8088. The accounts and the other addresses are the same as above. To stop it,
use the same command with `down` instead of `up -d --build --wait`.

### Test

Run the tests with `.\mvnw.cmd verify` from `backend/`. They start their own containers, so only Docker is needed.

## The problem, measured

500 buyers press Buy at the same moment, twice each, for 100 pairs. Three runs per endpoint:

| Endpoint | Pairs sold | Oversold |
|---|---|---|
| Naive: count the orders, then insert | 139 to 184 | **39 to 84** |
| DropZone: one atomic Redis Lua script | exactly 100 | **0** |

With the naive endpoint, every extra buyer was told the purchase succeeded.

Three API instances behind Nginx then handled a spike of **2,000 purchase attempts per second** for 1,000 pairs: exactly
1,000 orders, no errors, and a p99 between 24 and 95 ms over three runs. Killing one instance during the spike changed
neither the number of orders nor the number of errors.

![Grafana during two spikes](load-tests/results/grafana-spike-2000.png)

Everything ran on one laptop. Conditions and latencies are in the [load test report](docs/LOAD_TEST_REPORT.md).

### And when something breaks?

One command kills Kafka, Redis, the worker, an API instance and PostgreSQL, one after another, each in the middle of a
sale with 1,200 buyers. Every time, exactly 1,000 of 1,000 pairs were sold and paid:

```powershell
.\scripts\chaos.ps1 -Kill all
```

How each case is handled is in [Architecture](docs/ARCHITECTURE.md#failure-scenarios).

## Project structure

```
flash-sale/
├── backend/        Spring Boot service; one image runs as either api or worker
├── frontend/       React app
├── infra/          Docker Compose files; Nginx, Caddy, Prometheus and Grafana config
├── load-tests/     k6 scripts and saved results
├── scripts/        Crash tests
├── docs/           Architecture, API, progress, decision records and images
└── .github/        CI/CD workflows
```

## Documentation

- [Progress](docs/PROGRESS.md)
- [Architecture](docs/ARCHITECTURE.md)
- [API](docs/API.md)
- [Load test report](docs/LOAD_TEST_REPORT.md)
- [Architecture decision records](docs/adr/README.md)

## License

[MIT](LICENSE)
