# Payments Ledger

[![Build](https://github.com/ALukeDev/payments-ledger/actions/workflows/build.yaml/badge.svg?branch=main)](https://github.com/ALukeDev/payments-ledger/actions/workflows/build.yaml)

A payments ledger where users hold accounts and send money to each other. Every movement of money is recorded as balanced, append-only entries.

**Status:** early development. Users can register, log in, open accounts, add test money and pay each other. Every transfer publishes an event to Kafka, and the notifications service emails the person who was paid.

## Design goals

- A transfer happens exactly once or not at all, even when clients retry or requests race.
- Balances can always be explained and rebuilt from the entries behind them.
- Payments keep working when Kafka or the notifications service is down.

## Planned stack

Java 25, Spring Boot 4, PostgreSQL, Flyway, Kafka, Gradle, Docker Compose and Testcontainers.

## Running it

You need Java 25 and Docker. The Gradle wrapper downloads the right version of Gradle.

```sh
./gradlew build                     # compile and run the tests
docker compose up -d --wait         # start Postgres, Kafka, Mailpit and Grafana
./gradlew :ledger-service:bootRun   # start the ledger on port 8080
./gradlew :notifications-service:bootRun   # in another terminal, start notifications on port 8081
curl -i localhost:8080/api/registrations -H 'Content-Type: application/json' -d '{"email":"alice@example.com"}'
```

Health checks are on separate ports, at http://localhost:9080/actuator/health for the ledger and http://localhost:9081/actuator/health for notifications.

Emails are caught by Mailpit at http://localhost:8025. Nothing is sent to real addresses.

Logs, metrics and traces are in Grafana at http://localhost:3000, under the "Ledger overview" dashboard.

The front end is in `frontend/` and needs Node 24:

```sh
cd frontend
npm ci
npm run dev        # http://localhost:5173, forwarding /api to the service on port 8080
npm run dev:mock   # the same pages answered by mocks, with no backend
npm test           # unit tests
npm run e2e        # browser tests in Chromium, Firefox and WebKit
```

Set `LEDGER_PORT` to point the front end at a service on another port.

The tests start their own containers. `docker compose down` stops the local database and keeps its data. Add `-v` to delete the data too.

## Roadmap

- [x] Foundation: service, database, migrations, tests and CI
- [x] Login, including trusted devices and password reset
- [ ] Accounts and transfers
- [ ] Events and notifications
- [ ] Dashboards, alerts and load tests
- [ ] External transfers through a simulated bank

The [design specification](docs/design.md) covers the data model, transfer flow, security, failure handling and rejected alternatives. The [front-end design](docs/frontend-design.md) describes the front end, and the [API contract](api/openapi.yaml) describes every endpoint.
