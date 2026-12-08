# AI Banking System

A monorepo of independently runnable Spring Boot microservices for an AI-assisted
banking platform. The Maven parent aggregates the build, but each service is its
own application with its own dependencies, configuration, database, and release
lifecycle.

## Services

| Module | Port | Database | Responsibility |
| ------ | ---- | -------- | -------------- |
| `account-service` | `8081` | `account_db` | Accounts, balances, lifecycle, saga holds, and ledger |
| `api-gateway` | `8090` | — | Edge routing (skeleton) |
| `transaction-service` | `8082` | `transaction_db` | Transfer saga orchestration |
| `payment-service` | `8083` | — | Payments (skeleton) |
| `fraude-detection-service` | `8084` | — | Fraud checks (skeleton) |
| `notification-service` | `8085` | — | Customer notifications (skeleton) |

Only services with code and a database are implemented today. The remaining
modules contain their Spring Boot shell and dependencies.

Each service exposes Spring Boot Actuator health/info endpoints, for example:

```text
http://localhost:8081/actuator/health
http://localhost:8082/actuator/health
```

## Architecture rules

- Each service is a separate Spring Boot executable JAR.
- Each service owns its database. No service reads another service's tables.
- Services communicate through APIs or events, not shared persistence.
- The parent POM manages versions and modules; service-specific dependencies live in the service POM.
- Services can be deployed independently even though they share one repository and build.

This repository is a monorepo. Microservices are an architecture and deployment
model, not a requirement to use one Git repository per service.

## Project layout

```text
ai-banking-system/
├── pom.xml                          # Parent/aggregator POM
├── docker-compose.yml               # Local PostgreSQL, Redis, Kafka, ZooKeeper
├── docker/postgres/init/            # Creates one database per service
├── account-service/
├── transaction-service/
├── api-gateway/
├── payment-service/
├── fraude-detection-service/
├── notification-service/
├── .gitignore
└── README.md
```

## Prerequisites

- JDK 21
- Maven 3.9+
- Docker Desktop

Verify the toolchain:

```bash
java -version
mvn -version
```

## Build

Build and verify every service from the repository root:

```bash
mvn clean verify
```

Build one service:

```bash
mvn -pl account-service -am clean package
```

The executable JAR is written to the service's `target/` directory.

## Start local infrastructure

Start PostgreSQL, Redis, Kafka, and ZooKeeper:

```bash
docker compose up -d
```

The PostgreSQL init script creates:

- `account_db`
- `transaction_db`

It runs only when the PostgreSQL data volume is first initialized. If the volume
already exists, either recreate the local volume (destructive) or create the
databases manually:

```bash
# Destructive: removes local Docker data
docker compose down -v
docker compose up -d

# Or create the databases without deleting the volume
docker compose exec postgres createdb -U banking-system account_db
docker compose exec postgres createdb -U banking-system transaction_db
```

Local PostgreSQL connection details:

| Setting  | Value            |
| -------- | ---------------- |
| Host     | `localhost`      |
| Port     | `5432`           |
| Username | `banking-system` |
| Password | `secret`         |

These credentials are for local development only.

## Database migrations

Each service owns its database schema and applies migrations with Flyway at
startup:

- `account-service/src/main/resources/db/migration/` → `account_db`
- `transaction-service/src/main/resources/db/migration/` → `transaction_db`

Hibernate runs with `ddl-auto: validate`, so it checks entities against the
migrated schema but never changes it. Schema changes require a new
`V<n>__<description>.sql` migration.

## Run services

Run each service in its own terminal:

```bash
mvn -pl account-service spring-boot:run
mvn -pl transaction-service spring-boot:run
```

Or run a built JAR:

```bash
java -jar account-service/target/account-service-0.0.1-SNAPSHOT.jar
```

Database URLs and credentials can be overridden with environment variables:

| Service | URL variable | Default |
| ------- | ------------ | ------- |
| Account | `ACCOUNT_DB_URL` | `jdbc:postgresql://localhost:5432/account_db` |
| Transaction | `TRANSACTION_DB_URL` | `jdbc:postgresql://localhost:5432/transaction_db` |

Shared overrides:

- `DB_USERNAME`
- `DB_PASSWORD`
- `ACCOUNT_SERVICE_URL` (used by transaction-service, default `http://localhost:8081`)

## Account service API

Base URL: `http://localhost:8081`

| Method | Endpoint | Purpose |
| ------ | -------- | ------- |
| `POST` | `/api/accounts` | Create a customer and account |
| `GET` | `/api/accounts` | List accounts |
| `GET` | `/api/accounts/{id}` | Get an account |
| `GET` | `/api/accounts/number/{accountNumber}` | Get an account by number |
| `GET` | `/api/accounts/{id}/balance` | Balance, held amount, and available balance |
| `PATCH` | `/api/accounts/{id}/limit` | Update the daily transaction limit |
| `PATCH` | `/api/accounts/{id}/block` | Block an account (fraud response) |
| `PATCH` | `/api/accounts/{id}/unblock` | Unblock an account |
| `PATCH` | `/api/accounts/{id}/close` | Close an account |
| `GET` | `/api/accounts/{id}/holds` | List holds |
| `POST` | `/api/accounts/{id}/holds` | Reserve funds for a saga step |
| `POST` | `/api/accounts/{id}/holds/{holdId}/capture` | Convert a hold into a debit |
| `POST` | `/api/accounts/{id}/holds/{holdId}/release` | Release a hold (compensation) |
| `POST` | `/api/accounts/{id}/credits` | Idempotent credit |

Every hold and credit requires an `operationId` and `sagaId`. Replaying an
`operationId` with different parameters returns `409 Conflict`.

## Transaction service API

Base URL: `http://localhost:8082`

| Method | Endpoint | Purpose |
| ------ | -------- | ------- |
| `POST` | `/api/transfers` | Start a transfer saga (`Idempotency-Key` header required) |
| `GET` | `/api/transfers` | List transfers, optional `?status=` filter |
| `GET` | `/api/transfers/{id}` | Get a transfer by id |
| `GET` | `/api/transfers/saga/{sagaId}` | Get a transfer by saga id |

Create a transfer:

```bash
curl -i -X POST http://localhost:8082/api/transfers \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: transfer-demo-1" \
  -d '{
    "fromAccountId": 1,
    "toAccountId": 2,
    "amount": 150.00,
    "currency": "INR",
    "description": "Transfer to ACC-DEMO-2"
  }'
```

The response is the persisted saga with one of these statuses:

| Status | Meaning |
| ------ | ------- |
| `PENDING` | Saga created, no remote step completed yet |
| `FUNDS_RESERVED` | Hold created on the source account |
| `SOURCE_DEBITED` | Hold captured; source balance reduced |
| `COMPLETED` | Destination credited |
| `COMPENSATING` | A compensation step is running |
| `FAILED` | Saga stopped and compensated (or never moved money) |
| `REQUIRES_REVIEW` | Ambiguous remote outcome; manual reconciliation needed |

### Saga flow

1. `POST /api/accounts/{fromId}/holds` reserves the amount.
2. `POST /api/accounts/{fromId}/holds/{holdId}/capture` debits the source.
3. `POST /api/accounts/{toId}/credits` credits the destination.
4. On a definite step failure, the orchestrator releases the hold or refunds the
   source and marks the saga `FAILED`.
5. On a transport timeout, the orchestrator cannot know whether the remote call
   was applied, so it marks the saga `REQUIRES_REVIEW` rather than risk moving
   money twice.

Each step uses a deterministic operation id (`transfer:{sagaId}:hold`,
`transfer:{sagaId}:credit`, `transfer:{sagaId}:refund`), so retries are safe.
Replaying a transfer with the same `Idempotency-Key` returns the existing saga;
reusing the key with different parameters returns `409 Conflict`.

## Adding another service

1. Create the module at the repository root, for example `payment-service/`.
2. Add a child `pom.xml` whose parent points to the root POM.
3. Register it in the root `pom.xml` under `<modules>`.
4. Give it a unique port and database name.
5. Add its source under `src/main/java` and configuration under `src/main/resources`.
6. Keep its persistence private to that service.

Example child POM header:

```xml
<parent>
    <groupId>com.aibanking</groupId>
    <artifactId>ai-banking-system</artifactId>
    <version>0.0.1-SNAPSHOT</version>
    <relativePath>../pom.xml</relativePath>
</parent>

<artifactId>payment-service</artifactId>
<packaging>jar</packaging>
```
