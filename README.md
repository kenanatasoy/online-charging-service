# Online Charging Service

A small **online charging (credit-control) service**, inspired by the Diameter **Ro/Gy** flow used by mobile operators, built with **hexagonal architecture** and **DDD** in Java 21 / Spring Boot 3.

A subscriber's session reserves units from a prepaid balance, reports usage, gets re-granted, and finally terminates; every step is persisted in PostgreSQL and published to Kafka for downstream rating/billing. The same use case is exposed over **REST** and **gRPC**, and committed usage events are streamed live over **gRPC server streaming** and **WebSocket**.

The local environment is provisioned with **Terraform** (kind cluster + Argo CD) and the workloads are deployed **GitOps-style by Argo CD** from this repository.

| Diameter (Ro/Gy) | REST | gRPC (`charging.v1.CreditControl`) |
|---|---|---|
| CCR-Initial | `POST /api/v1/sessions` | `Initial` |
| CCR-Update | `PUT /api/v1/sessions/{id}` | `Update` |
| CCR-Termination | `POST /api/v1/sessions/{id}/terminate` | `Terminate` |
| DIAMETER_CREDIT_LIMIT_REACHED (4012) | `402 CREDIT_LIMIT_REACHED` | `RESOURCE_EXHAUSTED` |
| DIAMETER_USER_UNKNOWN (5030) | `404 NOT_FOUND` | `NOT_FOUND` |
| Live usage of an account | `ws://…/ws/usage?accountId=…` (WebSocket) | `WatchUsage` (server stream) |

## Architecture

```mermaid
flowchart LR
    REST[REST adapter] --> UC([CreditControlUseCase<br/>inbound port])
    GRPC[gRPC adapter] --> UC
    GRPC -. WatchUsage .-> UF([UsageFeed<br/>inbound port])
    WS[WebSocket adapter] -.-> UF
    UC --> DS[CreditControlService<br/>domain, framework-free]
    DS --> AR([AccountRepository])
    DS --> SR([SessionRepository])
    DS --> EP([UsageEventPublisher])
    AR --> PG[(PostgreSQL<br/>JPA + Flyway)]
    SR --> PG
    EP --> K[[Kafka<br/>charging.usage-events]]
    EP --> F[In-memory feed<br/>after commit]
    F --> UF
```

- **Domain** (`domain/`): `Account` aggregate (balance, reservations), `ChargingSession`, value objects and domain events. No Spring imports.
- **Ports** (`application/port`): inbound use case and outbound repository / publisher interfaces.
- **Adapters** (`adapter/`): REST, gRPC and WebSocket in; JPA, Kafka and the live feed out.
- **Live feed:** events reach streaming clients only **after the transaction commits**, so a client never sees a grant that was rolled back (e.g. by an optimistic-locking conflict). Kafka stays the durable, cross-instance channel.
- **Transactions** are applied by a decorator in `config/`, keeping the domain free of framework annotations.
- **Concurrency:** optimistic locking (`@Version`) on accounts prevents double-spending under parallel updates.
- **Ordering:** Kafka events are keyed by account, so one subscriber's events stay ordered within a partition.

## Run locally

```bash
docker compose up -d          # PostgreSQL + Kafka
mvn spring-boot:run           # REST/WebSocket on :8080, gRPC on :9090

curl -X POST localhost:8080/api/v1/sessions -H 'Content-Type: application/json' \
  -d '{"sessionId":"s-1","accountId":"905551112233","requestedUnits":100}'

# gRPC (server reflection is enabled, so no .proto file is needed)
grpcurl -plaintext localhost:9090 list
grpcurl -plaintext -d '{"session_id":"s-2","account_id":"905551112233","requested_units":50}' \
  localhost:9090 charging.v1.CreditControl/Initial

# Live usage stream of one account
grpcurl -plaintext -d '{"account_id":"905551112233"}' localhost:9090 charging.v1.CreditControl/WatchUsage
websocat 'ws://localhost:8080/ws/usage?accountId=905551112233'
```

The API contract is in [`src/main/proto/charging/v1/credit_control.proto`](src/main/proto/charging/v1/credit_control.proto).

## Tests

```bash
mvn test      # unit tests: domain, gRPC adapter over an in-process channel, WebSocket handler, live feed
mvn verify    # + Testcontainers integration tests through REST, gRPC and WebSocket (PostgreSQL, Kafka; needs Docker)
```

## Deploy: Terraform + Argo CD (GitOps)

```mermaid
flowchart LR
    TF[Terraform<br/>infra/terraform/local] --> KIND[kind cluster]
    TF --> ARGO[Argo CD<br/>Helm release]
    TF --> SEC[Namespace + DB Secret]
    TF --> ROOT[root Application<br/>app of apps]
    ROOT -->|watches Git| APPS[deploy/argocd/apps]
    APPS --> DEPS[charging-dependencies<br/>PostgreSQL + Kafka]
    APPS --> SVC[online-charging-service<br/>Helm chart]
```

- **Terraform** owns the platform: the kind cluster, Argo CD, the namespace and a generated DB password (secrets never go into Git).
- **Argo CD** owns the workloads: a root *app of apps* syncs everything under `deploy/argocd/apps`, with automated sync, pruning and self-healing. A change merged to `main` is rolled out by Argo CD, not by a CI script.
- **Helm chart** `deploy/helm/online-charging-service`: HTTP + gRPC ports, startup/readiness/liveness probes, Prometheus scraping, DB password from a Secret; `values-local.yaml` holds the kind overrides.

Requirements: Docker, [kind](https://kind.sigs.k8s.io/), Terraform ≥ 1.6, kubectl.

```bash
cd infra/terraform/local
terraform init
terraform apply          # ~5 min: cluster, image build + load, Argo CD, root app

kubectl -n argocd get applications          # charging-dependencies, online-charging-service
curl -X POST localhost:8080/api/v1/sessions -H 'Content-Type: application/json' \
  -d '{"sessionId":"k8s-1","accountId":"905551112233","requestedUnits":100}'
grpcurl -plaintext localhost:9090 list

terraform destroy
```

`terraform output argocd_ui` prints how to open the Argo CD UI.

## CI

- **Build and test:** `mvn verify`, including the Testcontainers integration tests.
- **Manifests:** `helm lint`, and `kubeconform` on the rendered chart, the dependency manifests and the Argo CD Applications.
- **Terraform:** `fmt -check` and `validate`.
- **GitOps end-to-end** (`gitops-e2e.yml`, on `main`): runs `terraform apply` on the runner, waits for Argo CD to sync the app from Git, then calls the service over REST and gRPC.

## Roadmap

- [x] gRPC API with server-streaming usage feed
- [x] WebSocket live usage feed
- [x] Terraform-provisioned local cluster with Argo CD GitOps
- [ ] Real Diameter interface (e.g. jDiameter) alongside REST
- [ ] Transactional outbox for exactly-once event publishing
- [ ] Rating rules (tariffs, rating groups) as a separate bounded context
- [ ] Grafana dashboard for grant/usage metrics
