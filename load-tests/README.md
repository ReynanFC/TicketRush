# Load tests (k6)

Scripts for [k6](https://grafana.com/docs/k6/latest/), run with the official Docker image. They test the application
**running for real**, over HTTP. The concurrency tests in `src/test` answer "is it correct?"; these answer "how does it
behave under load?" (latency, throughput, which errors, where the bottleneck is).

| Script | What it does |
|---|---|
| `smoke.js` | 1 VU for 5 s, `GET /orders/{unknown}` → 404. The anatomy of a script |
| `create-order.js` | `setup()` puts a lot on sale, then 1 buyer creates 1 order |
| `opening-rush.js` | The opening of the sales: `TICKETS` tickets (500), `BUYERS` buyers (1000) at the same instant |

Results and what they mean: [RESULTS.md](RESULTS.md).

## Running

1. Postgres and the application, **outside the IDE** (the IDE adds `-XX:TieredStopAtLevel=1`, which turns off the
   optimizing JIT and makes the numbers worse):

   ```bash
   docker compose up -d postgres
   ./gradlew bootJar
   set -a; source .env; set +a
   java -jar build/libs/TicketRush-0.0.1-SNAPSHOT.jar
   ```

2. k6, from the project root (native Docker engine: `--network host` reaches `localhost`):

   ```bash
   docker run --rm -i --network host \
     -e K6_WEB_DASHBOARD=true -e K6_WEB_DASHBOARD_EXPORT=/scripts/report.html \
     -v "$PWD/load-tests:/scripts:Z" grafana/k6:2.4.0 run /scripts/opening-rush.js
   ```

   - Live dashboard at http://localhost:5665 while it runs; `report.html` when it ends (ignored by Git).
   - `-e BASE_URL=...` for another host or port, `-e BUYERS=... -e TICKETS=...` for another size.
   - Docker Desktop runs containers in a VM: `--network host` does not reach the host there. Use
     `-e BASE_URL=http://host.docker.internal:8080` instead.
   - `:Z` on the volume is for SELinux (Fedora).

3. A fresh JVM is cold: run once to warm up and measure from the second run on.

## Reading the summary

- `checks`: your own rules (`check(...)`), they never stop the test.
- `http_req_failed`: k6's rule. By default any status outside 200–399 is a failure; `opening-rush.js` declares 201 and
  503 as expected, so only a real error counts.
- `http_req_duration{name:create-order}`: only the purchase, without the `setup()` requests (tag `name`).
- Look at the median and at p95/p99, not at the average: the tail is where the users complain.
- `thresholds`: pass/fail criteria. A failed threshold is a result, not a broken script.
