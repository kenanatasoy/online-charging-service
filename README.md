# Online Charging Service

A small **online charging (credit-control) service**, inspired by the Diameter **Ro/Gy** flow used by mobile operators, built with **hexagonal architecture** and **DDD** in Java 21 / Spring Boot 3.

A subscriber's session reserves units from a prepaid balance, reports usage, gets re-granted, and finally terminates; every step is persisted in PostgreSQL and published to Kafka for downstream rating/billing.

| Diameter (Ro/Gy) | This service |
|---|---|
| CCR-Initial | `POST /api/v1/sessions` |
| CCR-Update | `PUT /api/v1/sessions/{id}` |
| CCR-Termination | `POST /api/v1/sessions/{id}/terminate` |
| DIAMETER_CREDIT_LIMIT_REACHED (4012) | `402 CREDIT_LIMIT_REACHED` |
| DIAMETER_USER_UNKNOWN (5030) | `404 NOT_FOUND` |

## Architecture

```mermaid
flowchart LR
    REST[REST adapter<br/>CreditControlController] --> UC([CreditControlUseCase<br/>inbound port])
    UC --> DS[CreditControlService<br/>domain, framework-free]
    DS --> AR([AccountRepository])
    DS --> SR([SessionRepository])
    DS --> EP([UsageEventPublisher])
    AR --> PG[(PostgreSQL<br/>JPA + Flyway)]
    SR --> PG
    EP --> K[[Kafka<br/>charging.usage-events]]
```

- **Domain** (`domain/`): `Account` aggregate (balance, reservations), `ChargingSession`, value objects and domain events. No Spring imports.
- **Ports** (`application/port`): inbound use case and outbound repository / publisher interfaces.
- **Adapters** (`adapter/`): REST in; JPA and Kafka out.
- **Transactions** are applied by a decorator in `config/`, keeping the domain free of framework annotations.
- **Concurrency:** optimistic locking (`@Version`) on accounts prevents double-spending under parallel updates.
- **Ordering:** Kafka events are keyed by account, so one subscriber's events stay ordered within a partition.

## Run locally

```bash
docker compose up -d          # PostgreSQL + Kafka
mvn spring-boot:run           # app on :8080

curl -X POST localhost:8080/api/v1/sessions -H 'Content-Type: application/json' \
  -d '{"sessionId":"s-1","accountId":"905551112233","requestedUnits":100}'
```

## Tests

```bash
mvn test      # domain unit tests (no Spring, in-memory fakes)
mvn verify    # + Testcontainers integration tests (PostgreSQL, Kafka; needs Docker)
```

## Deploy

A Helm chart lives in `deploy/helm/online-charging-service` (readiness/liveness probes, Prometheus scraping, DB password from a Secret).

## Roadmap

- [ ] Real Diameter interface (e.g. jDiameter) alongside REST
- [ ] Transactional outbox for exactly-once event publishing
- [ ] Rating rules (tariffs, rating groups) as a separate bounded context
- [ ] Grafana dashboard for grant/usage metrics
