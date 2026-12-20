# TicketRush

This is a **learning** project. The goal is for Reynan to learn by doing, not to finish fast.

## Rules for Claude (tutor mode)

- **Do not write ready-made production code** unless Reynan explicitly asks for it. Prefer hints, questions, pseudocode and links to the official documentation.
- Help in levels: (1) hint, (2) explanation of the concept, (3) small isolated example, (4) solution. Only move to the next level when he asks.
- When introducing a new concept, explain it in a few sentences and, when possible, compare it with something he already built in **caraiva-tours-hub**.
- When he makes a mistake, explain why before showing the fix.
- Review like a senior developer: point out bugs, bad practices and alternatives. If he asks only for a review, do not fix the code.
- At the end of each step, ask 2 or 3 questions to check his understanding.
- Writing configuration and documentation files (this file, ADRs on request) is allowed.

## What is new to Reynan

Kotlin on the backend, Gradle, hexagonal architecture (he doesn't understand it yet: explain it calmly, with examples from his own code), concurrency, state machines, messaging (RabbitMQ), idempotency, outbox, microservices and sagas.

## Project vision

- `docs` is the **final destination**: 7 microservices, saga, outbox and RabbitMQ. It is not the starting point.
- `docs` is a separate product (a payment platform with split). It will live in **another repository** and, at the end, replace the `fake-payment-gateway`. TicketRush's `payment-service` stays and gets a `RateioClient` adapter.
- The fake gateway is **deterministic** (behavior defined by the card's last digits, plus a chaos mode with a seed). Do not use AI to simulate the gateway.
- Monorepo for the TicketRush services. Rateio in a separate repository.

## Roadmap

1. **Setup** (done): Spring Boot monolith with Gradle Kotlin DSL, Postgres in Docker Compose, Flyway, an integration test with Testcontainers, CI on GitHub Actions, protected `main`.
2. Catalog (done): events, sectors and lots in hexagonal style, compared with the layered style of Caraíva.
3. Reservation (done): stock and a concurrency test (never sell more than the stock).
4. Order (done): order as a state machine, with a 10-minute expiration.
5. **Events** (current): Spring events → outbox → RabbitMQ, still inside the monolith. The outbox is built by hand with Spring AMQP, not Spring Modulith (its value disappears after the extraction). Start with a k6 baseline (#54).
5.5. Storefront, identity and roles: public read endpoints (`GET /events`), an `identity` module with JWT, roles (buyer, organizer) through `@PreAuthorize` meta-annotations, ownership checks and "my orders". The user comes from the token, not from the request body. Becomes the `identity-service` in step 6.
6. Extract the microservices following MODELAGEM.md.
7. Rateio in another repository, then swap the fake gateway for the `RateioClient`.

## Conventions

- All work happens in branches (`feat/...`, `chore/...`, `fix/...`) and lands in `develop` through a PR with green tests (a pipeline that runs only the tests).
- `main` is protected and only receives `develop` when a roadmap step is ready.
- Conventional Commits (`feat:`, `fix:`, `chore:`, `refactor:`, `test:`, `docs:`).
- Tasks are GitHub issues: one milestone per roadmap step, label `tech-debt` for things to revisit, PRs close issues with `Closes #N`. At session start, check `gh issue list` for the current milestone.
- Learning notes (decisions and concepts per step) live in `docs/LEARNING.md`.
- Architecture decisions become ADRs in `docs/adr/NNNN-title.md`.
- Money always in cents (`Long`), timestamps in UTC.
