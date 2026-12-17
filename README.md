# Payments Ledger

A payments ledger where users hold accounts and send money to each other. Every movement of money is recorded as balanced, append-only entries.

**Status:** design stage. No application code yet.

## Design goals

- A transfer happens exactly once or not at all, even when clients retry or requests race.
- Balances can always be explained and rebuilt from the entries behind them.
- Payments keep working when Kafka or the notifications service is down.

## Planned stack

Java 25, Spring Boot 4, PostgreSQL, Flyway, Kafka, Gradle, Docker Compose and Testcontainers.

## Roadmap

- [ ] Foundation: service, database, migrations, tests and CI
- [ ] Login
- [ ] Accounts and transfers
- [ ] Events and notifications
- [ ] Dashboards, alerts and load tests
- [ ] External transfers through a simulated bank

The [design specification](docs/design.md) covers the data model, transfer flow, security, failure handling and rejected alternatives.
