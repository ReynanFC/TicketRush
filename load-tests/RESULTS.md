# Load test results

## Baseline: monolith at the end of step 4 (2026-12-14)

The reference for steps 5 (outbox) and 6 (microservices): same script, same sizes.

### Environment

| | |
|---|---|
| Machine | AMD Ryzen 7 8700G (16 threads), 14 GiB RAM, Fedora |
| Application | `develop` at `ac8818c` (step 4 + Idempotency-Key), `java -jar`, OpenJDK 25, virtual threads |
| Database | PostgreSQL 17.11 (Docker, native engine), Hikari pool: 10 connections (default) |
| k6 | v2.4.0 (`grafana/k6`), **same machine** as the application and the database |
| Scenario | `opening-rush.js`: 500 tickets, 1000 buyers, `per-vu-iterations` (1 attempt each, all at once), 1 ticket each |

### Correctness: always right

Every run: **exactly 500 AWAITING_PAYMENT, 500 REJECTED, 0 × 503, 0 × 5xx.** Never one ticket too many.

### Latency of `POST /orders` (`http_req_duration{name:create-order}`)

| Run | median | p90 | p95 | max | iterations/s |
|---|---|---|---|---|---|
| warm-up (cold JVM) | 2.30 s | 2.72 s | 2.75 s | 2.86 s | 321 |
| 1 | 1.79 s | 2.02 s | 2.04 s | 2.08 s | 457 |
| 2 | 1.74 s | 1.97 s | 1.99 s | 2.02 s | 471 |
| 3 | 1.46 s | 1.80 s | 1.82 s | 1.86 s | 512 |
| IDE run (`TieredStopAtLevel=1`) | 1.84 s | 2.46 s | 2.49 s | 2.60 s | 371 |

The IDE run is kept only as a warning: with the optimizing JIT off, p95 was ~25–35 % worse.

### What the numbers say

- **The latency is a queue, not slowness.** Everyone wants the same `lot_stock` row and `FOR UPDATE` lets one buyer
  through at a time: ~1.9–2.0 ms per purchase, so 1000 purchases take ~2 s and
  **latency ≈ position in the queue × time per purchase**. The last buyer waits ~2 s, the median one ~1.5–1.8 s.
- **The 500 REJECTED buyers also waited in the queue** only to hear "sold out".
- **No 503:** the lock's 3 s timeout (ADR 0004) never fired. The pool (10 connections) limits how many transactions
  wait for the lock at once (≤ 10), so the real queue is in front of the pool, not in front of the lock (#41).
- **No 500:** nobody waited Hikari's 30 s `connectionTimeout`. By the same arithmetic that takes about
  30 s ÷ 2 ms ≈ 15 000 buyers on one lot at the same instant (#41).

### Estimated capacity (one lot, this machine)

- **Burst:** p95 < 2 s up to about **1000 buyers** at the same instant.
- **Sustained:** ~500 purchases/s on one lot; above that the queue grows until the 30 s timeout. With a margin
  (70–80 %), **~350–400/s**.
- Several lots do not share the row: the limit moves to the pool, the CPU and Postgres. Not measured yet.

These are estimates from one scenario, with k6 competing for the CPU. The shape (a queue behind one row) is reliable;
the exact milliseconds are not.

### Next runs

- [ ] `BUYERS=5000`: prediction ~10 s max, still no errors
- [ ] Open model (`constant-arrival-rate`) above ~500/s: the queue should grow until Hikari's timeout gives **500**s (#41)
- [ ] Breakpoint (`ramping-arrival-rate` + `abortOnFail`) with a huge lot: the real capacity for p95 < 2 s
- [ ] Repeat after step 5 and step 6
