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

## 2. The real endpoint, same rush

**12 Dec 2026.** The same 500 buyers, pressing Buy twice each for 100 pairs, against the Redis Lua endpoint.
Accepted counts come from k6 and match the stock and reservations left in Redis after each run.

| Run | Stock | Accepted | Rejected | Oversold | Errors | p50 | p95 | p99 |
|---|---|---|---|---|---|---|---|---|
| 1 (cold start) | 100 | 100 | 900 | **0** | 0 | 2,114 ms | 3,255 ms | 3,441 ms |
| 2 | 100 | 100 | 900 | **0** | 0 | 246 ms | 523 ms | 582 ms |
| 3 | 100 | 100 | 900 | **0** | 0 | 761 ms | 2,036 ms | 2,757 ms |

Conditions are the same as above, except that the app ran from its packaged jar.

**These latencies are not a speed comparison with the naive endpoint.** Everything shares one busy laptop, the runs vary
widely, and 1,000 requests are too few. This test is about correctness. Phase 7 measures speed with resource limits,
several API instances and sustained load.

### What the first attempt uncovered

The first run of this test failed: 52% of requests errored, and clients saw 9 successes while Redis held 100
reservations. It did not oversell, but 91 units were held for buyers who had been told "try again".

- The app had started seconds earlier and the CPU was saturated, so Redis replies exceeded a 1 s timeout. Tomcat's
  default queue of 100 also refused connections. The timeout is now 3 s and the queue 1,000.
- A retry would have returned "accepted" without ever sending the event. Retries now send it again while no order
  exists. See [ADR 0003](adr/0003-idempotency-and-lost-replies.md).

### With login and rate limits

The same rush after Phase 3. Each of the 500 buyers has an account, a token and an IP address of their own, and every
rate limit is active. The latencies cover only the purchase requests.

| Run | Accepted | Rejected | Oversold | Errors | p50 | p95 | p99 |
|---|---|---|---|---|---|---|---|
| 1 | 100 | 900 | **0** | 0 | 482 ms | 685 ms | 780 ms |
| 2 | 100 | 900 | **0** | 0 | 262 ms | 383 ms | 413 ms |
| 3 | 100 | 900 | **0** | 0 | 293 ms | 458 ms | 528 ms |

Registering the buyers warms the JVM up before the rush, so these runs have no cold start.

**Reproduce it:** from `backend/`, start the app with the load test profile:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev,loadtest"
```

In a second terminal, from the repo root:

```powershell
docker run --rm -v "${PWD}/load-tests:/load-tests" -e BASE_URL=http://host.docker.internal:8081 grafana/k6:2.4.0 run /load-tests/scripts/spike-purchase.js
```

### With Kafka and Postgres orders

The rush after Phase 4, with the API and the worker as separate processes. Every accepted purchase now waits for Kafka's
acknowledgement, and the worker writes the orders.

| Run | Accepted | Orders in Postgres | Oversold | Errors | p50 | p95 | p99 |
|---|---|---|---|---|---|---|---|
| 1 | 100 | 100 | **0** | 0 | 836 ms | 1,044 ms | 1,342 ms |
| 2 | 100 | 100 | **0** | 0 | 371 ms | 786 ms | 1,162 ms |
| 3 | 100 | 100 | **0** | 0 | 641 ms | 2,673 ms | 2,912 ms |

## 3. Failures during the rush

**13 Dec 2026.** The same 500 buyers and 100 pairs, with one component stopped after the sale opened and before the
buyers arrived.

| Stopped | Accepted | Orders | Still in stock | Oversold |
|---|---|---|---|---|
| Worker, until after the rush | 100 | 100 | 0 | **0** |
| Kafka, for about 12 seconds | 94 | 94 | 6 | **0** |

- **Worker down:** buyers noticed nothing. The orders appeared once a new worker had taken over.
- **Kafka down:** 862 reservations were made and rolled back while buyers retried. 106 of the 1,000 presses ran out of
  retries and failed. All 94 buyers who were told "accepted" got an order, and the 6 remaining pairs stayed on sale.

Afterwards, stock plus active orders came to exactly 100 for each of the 20 sales created during the tests. What went
wrong along the way, and what it changed, is in [ADR 0008](adr/0008-reservation-claims-and-retries.md).

To repeat a failure run, add `-e PAUSE_SECONDS=6` to the k6 command and stop the component during that pause.

## 4. The waiting room

**13 Dec 2026.** 500 buyers join the queue at the same moment. Each waits to be admitted, buys, finds the order and pays.
The API and the worker are separate processes, and 100 users are admitted per second.

| Pairs | Bought | Orders paid | Oversold | Unexpected errors |
|---|---|---|---|---|
| 100 | 100 | 100 | **0** | 0 |
| 100 | 100 | 100 | **0** | 0 |
| 500 | 500 | 500 | **0** | 0 |

In the run with 500 pairs, the worker admitted five batches of 100, one second apart. Buyers waited 3.2 seconds at the
median and 5.6 at most, which includes their one-second polling. The crowd of 500 became a steady 100 per second.

The plain rush from section 2 was repeated with the buyers admitted beforehand: three runs, each with exactly 100
orders. In another run nobody paid within a limit of 15 seconds. All 100 orders expired and all 100 pairs went back on
sale, once each.

To repeat it, use the command from section 2 with `waiting-room.js`. Add `-e STOCK=500` to see all the batches.

## 5. DropZone under sustained spike load

Phase 7.
