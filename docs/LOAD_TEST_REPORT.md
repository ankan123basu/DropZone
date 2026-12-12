# Load test report

Only measured results appear here. Raw k6 summaries are in [`load-tests/results/`](../load-tests/results/).

## 1. Naive baseline: overselling

**12 Dec 2026.** The naive endpoint counts the orders, compares the count with the stock, then inserts.
500 buyers press Buy at the same moment, twice each, for 100 pairs.

| Run | Stock | Orders in Postgres | Oversold | p50 | p95 | p99 |
|---|---|---|---|---|---|---|
| 1 | 100 | 184 | **84** | 422 ms | 689 ms | 763 ms |
| 2 | 100 | 157 | **57** | 184 ms | 308 ms | 347 ms |
| 3 | 100 | 139 | **39** | 174 ms | 290 ms | 338 ms |

No requests failed. Every oversold buyer received a normal success response, so nothing in the error rate reveals
the problem. Run 1 hit a freshly started JVM, which makes it slower and widens the race window.

**Conditions:** Intel Core i5-1240P, 16 GB RAM, Windows 11, Docker Desktop (16 CPUs, 8 GB). One app instance on the
host with Spring Boot's default pool of 10 database connections, Postgres 16 in Docker with no resource limits,
and k6 2.4.0 on the same machine. Because the load generator shares the CPU with the app, treat the latencies as
rough. The oversell counts are the point of this test.

**Reproduce it:** start the services (see the [README](../README.md#run-locally)), then from `backend/` run:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev,naive"
```

In a second terminal, from the repo root:

```powershell
docker run --rm -v "${PWD}/load-tests:/load-tests" -e BASE_URL=http://host.docker.internal:8081 grafana/k6:2.4.0 run /load-tests/scripts/naive-oversell.js
```

## 2. DropZone under spike load

Phase 7.
