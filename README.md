# Payments Ledger

A payments ledger where users hold accounts and send money to each other. Every movement of money is recorded as balanced, append-only entries.

**Status:** early development. The service starts, connects to Postgres and reports its health. No ledger features yet.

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
docker compose up -d --wait         # start Postgres
./gradlew :ledger-service:bootRun   # start the service on port 8080
curl localhost:8080/actuator/health/readiness
```

The tests start their own Postgres container. `docker compose down` stops the local database and keeps its data. Add `-v` to delete the data too.

## Roadmap

- [ ] Foundation: service, database, migrations, tests and CI
- [ ] Login
- [ ] Accounts and transfers
- [ ] Events and notifications
- [ ] Dashboards, alerts and load tests
- [ ] External transfers through a simulated bank

The [design specification](docs/design.md) covers the data model, transfer flow, security, failure handling and rejected alternatives.
