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

**Reproduce it:** start the services (see the [README](../README.md#develop)), then from `backend/` run:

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
widely, and 1,000 requests are too few. This test is about correctness. [Section 5](#5-dropzone-under-sustained-spike-load) measures speed with
resource limits, several API instances and sustained load.

### What the first attempt uncovered

The first run of this test failed: 52% of requests errored, and clients saw 9 successes while Redis held 100
reservations. It did not oversell, but 91 units were held for buyers who had been told "try again".

- The app had started seconds earlier and the CPU was saturated, so Redis replies exceeded a 1 s timeout. Tomcat's
  default queue of 100 also refused connections. The timeout is now 3 s and the queue 1,000.
- A retry would have returned "accepted" without ever sending the event. Retries now send it again while no order
  exists. See [ADR 0003](adr/0003-idempotency-and-lost-replies.md).

### With login and rate limits

The same rush after login and rate limits were added. Each of the 500 buyers has an account, a token and an IP address of their own, and every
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

The rush after Kafka and the worker were added, with the API and the worker as separate processes. Every accepted purchase now waits for Kafka's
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

**13 Dec 2026.** Three API instances and one worker behind Nginx. The number of purchase attempts rises from 0 to the
target in 10 seconds, stays there for 20 and falls for 5. The rate does not depend on the server: a slow server gets the
same number of requests. There are as many buyers as attempts per second, each with an account, a token and an address of their own.

| Target rate | Attempts | Pairs | Orders | Oversold | Errors | p50 | p95 | p99 |
|---|---|---|---|---|---|---|---|---|
| 500/s | 13,749 | 250 | 250 | **0** | 0 | 3 ms | 7 ms | 15 ms |
| 1,000/s | 27,499 | 500 | 500 | **0** | 0 | 3 ms | 7 ms | 39 ms |
| 2,000/s, run 1 | 54,999 | 1,000 | 1,000 | **0** | 0 | 6 ms | 36 ms | 95 ms |
| 2,000/s, run 2 | 54,999 | 1,000 | 1,000 | **0** | 0 | 5 ms | 15 ms | 47 ms |
| 2,000/s, run 3 | 54,999 | 1,000 | 1,000 | **0** | 0 | 5 ms | 12 ms | 24 ms |
| 3,500/s | 83,618 | 1,500 | 1,500 | **0** | 0 | 267 ms | 443 ms | 539 ms |

Most attempts are rejections: "sold out", or "limit reached" for buyers who already have a pair. They take the same path
through login, rate limits and Redis, but they skip Kafka. After each run, stock and open reservations in Redis were 0.

![Grafana during two spikes to 2,000 attempts per second](../load-tests/results/grafana-spike-2000.png)

**Where the limit is.** At 3,500 per second, k6 ran out of simulated users and could not send 12,631 attempts. The system
peaked at about 3,100 per second. All three API instances used their full two cores, while Redis stayed at 71% and
Postgres at 70% of one. More API instances should therefore raise the limit, but this laptop has no spare cores to show
it. The trace below points to a cheaper gain: six of the seven Redis calls in a purchase belong to the two rate limits.

![Trace of one purchase](images/trace.png)

### An API instance crashes during the spike

One of the three instances was killed shortly after the start of a spike to 2,000 per second.

| Attempts | Orders | Oversold | Errors seen by buyers | Retried | p50 | p95 | p99 |
|---|---|---|---|---|---|---|---|
| 53,212 | 1,000 | **0** | 0 | 5 | 6 ms | 594 ms | 779 ms |

The other two took over, but four cores were not quite enough. Replies became slower, and k6 could not send 1,787
attempts. After its restart the third instance got its share of the traffic again.

### 2,000 people in the waiting room

2,000 buyers join at once for 1,000 pairs, wait, buy and pay. All 1,000 pairs were sold and paid, the other 1,000 buyers
were told "sold out", and none of the 24,523 requests failed. Buyers were admitted after 5.5 seconds at the median and
10.2 at most.

### Conditions

Intel Core i5-1240P, 16 GB RAM, Windows 11, Docker Desktop (16 CPUs, 8 GB). k6 2.4.0 ran on the same machine, next to
the system under test, without a limit. 1% of requests were traced.

| Container | CPU | Memory |
|---|---|---|
| API, each of 3 | 2 cores | 640 MB |
| Worker (two cores since section 6) | 1 core | 640 MB |
| PostgreSQL 16 | 1 core | 512 MB |
| Redis 7 | 1 core | 384 MB |
| Kafka 4.3 | 1 core | 1 GB |
| Nginx | 1 core | 128 MB |

Everything shares one laptop and no real network is involved. The numbers show how the system behaves, not what it would
reach in production. The runs followed each other on a warm system.

**Reproduce it:** set `TRACING_SAMPLE_RATE=0.01` in `.env` and start the complete system (see the
[README](../README.md#run-locally)). Then, from the repo root:

```powershell
docker run --rm --network dropzone_default -v "${PWD}/load-tests:/load-tests" -e BASE_URL=http://nginx -e RATE=2000 -e STOCK=1000 grafana/k6:2.4.0 run /load-tests/scripts/spike-purchase.js
```

Grafana shows the run live at http://localhost:3001.

## 6. Crashes in the middle of a sale

**13 Dec 2026.** 1,200 buyers queue for 1,000 pairs, buy and pay. Once at least 200 pairs are reserved, one container is
killed and started again after 15 seconds. The buyers repeat unclear requests with the same key, as the website does.

| Killed | Sold and paid | Oversold | Stock check | Unexpected answers |
|---|---|---|---|---|
| Kafka | 1,000 | **0** | balanced | 0 |
| Redis | 1,000 | **0** | balanced | 0 |
| Worker | 1,000 | **0** | balanced | 0 |
| One of three API instances | 1,000 | **0** | balanced | 0 |
| PostgreSQL | 1,000 | **0** | balanced | 0 |

### What the crash of the worker uncovered

The first run passed, but the buyers waited far too long. After the restart the worker saved only 9 orders per second.

1. **The metrics** showed that each order spent 300 ms in Postgres, while the CPU of the worker was idle.
2. **The cause** was "my orders", which every waiting buyer asks for again and again. The table had no index on the user,
   so each of these requests read all 17,710 orders. Waiting buyers slowed down what they were waiting for.
3. **The fix** is one index. The query went from 1.4 to 0.1 ms.

Most of the remaining pause was Java starting on one CPU core, so the worker now has two. Kafka also notices a dead
worker after 15 seconds instead of 45. Time from the first to the last of the 1,000 orders, one run each:

| Version | Time |
|---|---|
| First version | 140 s |
| With the index | 114 s |
| Also two cores and 15 seconds | 57 s |
| Also a second worker | 22 s |

**Reproduce it:** start the complete system, then run `.\scripts\chaos.ps1 -Kill worker`. For two workers, add
`--scale worker=2` to the `docker compose ... up` command.

## 7. The first rush after a start

**13 Dec 2026.** While recording the demo, the first drop on a freshly started system felt slow, so the same test ran
twice in a row. 1,500 buyers queued for 1,000 pairs, 100 per second were admitted, and every request was traced.

| Run | Sold and paid | Oversold | Purchase p50 | p95 | Slowest |
|---|---|---|---|---|---|
| Just started | 1,000 | **0** | 1,698 ms | 3,231 ms | 5,146 ms |
| A few minutes later | 1,000 | **0** | 49 ms | 166 ms | 276 ms |

Java starts by interpreting its code and compiles the busy parts while it runs. In the first run that work competed with
the buyers for the CPU, and all three API instances were at their limit. The result stayed correct, only slow.

The times come from the Nginx log. The laptop also recorded the screen, so compare the two runs and not the exact values.
Before a real drop, new instances should get some practice traffic first.

![Grafana: the slow first rush and the fast second one](images/grafana.png)
