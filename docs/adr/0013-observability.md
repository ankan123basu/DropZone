# 0013. Metrics, logs and traces

**Status:** Accepted
**Date:** 2026-12-13

## Context

A purchase crosses the API, Redis, Kafka, the worker and Postgres. During a rush we must see how many attempts succeed,
how long they take and where work piles up. For a single purchase we must be able to follow every step.

## Decision

- **Metrics for the crowd.** Prometheus reads `/actuator/prometheus` from each process every five seconds. Latencies are
  stored as buckets. Buckets from three instances can be added up, but three separate p99 values cannot.
- **Only the worker reports stock and queue length.** These numbers describe Redis and not a process. Reported by all
  four processes, they would be counted four times.
- **Traces for one purchase.** HTTP and Kafka pass the trace on in a header. The outbox breaks that chain, because
  another thread sends the event later. The trace ID is therefore stored inside the event, and the relay continues it.
- **JSON logs in Docker and production**, with `requestId` and `traceId` on every line that belongs to a request.
- **Noise is left out.** Scheduled jobs, health checks and Redis calls outside a request create no traces. The stock
  stream is not timed, because it stays open for minutes and would ruin every latency figure.

## Alternatives considered

- **logstash-logback-encoder**, as CLAUDE.md planned: Spring Boot can now write the same format by itself.
- **The OpenTelemetry Java agent:** traces more, including SQL, but it is another file to ship and hides what happens.
- **Spring Boot's OpenTelemetry starter:** would also push all metrics, which Prometheus already collects.

## Consequences

- A time series exists for each of the 20 newest sales. Older ones disappear, so the number cannot grow without end.
- Every request is traced in development. Load tests use 1%, because tracing costs CPU time.
- SQL statements are not in the trace. Their time shows up as the gap inside `reservations.created process`.

## Failure modes

- **Jaeger or Prometheus is down:** buying continues. Traces are dropped and the graphs have a gap.
- **The worker is down:** the stock and queue graphs stop, while the purchase graphs continue.
- **Postgres or Redis is down:** the sale gauges keep their last values. The failed attempts show the real problem.
