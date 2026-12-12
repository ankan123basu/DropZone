# DropZone

A flash-sale backend designed to sell limited stock to thousands of simultaneous buyers without overselling.

> **Status: in development.** The repository structure is in place and features are being built phase by phase.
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

| What | Where |
|---|---|
| API docs (Swagger) | http://localhost:8081/swagger-ui.html |
| Health | http://localhost:8081/actuator/health |
| Kafka UI | http://localhost:8090 |

Run the tests with `.\mvnw.cmd verify` from `backend/`. They start their own containers, so only Docker is needed.

## The problem, measured

An ordinary "count the orders, then insert" endpoint, with 500 simultaneous buyers and 100 pairs in stock,
sold **139 to 184 pairs** across three runs. Every extra buyer was told the purchase succeeded.
See the [load test report](docs/LOAD_TEST_REPORT.md).

## Project structure

```
flash-sale/
├── backend/        Spring Boot service; one image runs as either api or worker
├── frontend/       React app
├── infra/          Docker Compose files; Nginx, Caddy, Prometheus and Grafana config
├── load-tests/     k6 scripts and saved results
├── scripts/        Chaos tests, demo reset and seed data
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
