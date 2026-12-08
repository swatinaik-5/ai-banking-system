# AI Banking System

A monorepo of independently runnable Spring Boot microservices for an AI-assisted
banking platform. The Maven parent aggregates the build, but each service is its
own application with its own dependencies, configuration, database, and release
lifecycle.

## Services

| Module | Port | Database | Responsibility |
| ------ | ---- | -------- | -------------- |
| `services/account-service` | `8081` | `account_db` | Accounts, balances, lifecycle, saga holds, and ledger |
| `services/transaction-service` | `8082` | `transaction_db` | Money movements, history, and reconciliation |
| `services/ai-advisor-service` | `8083` | `ai_advisor_db` | AI-assisted financial insights and guidance |

Each service exposes Spring Boot Actuator health/info endpoints, for example:

```text
http://localhost:8081/actuator/health
http://localhost:8082/actuator/health
http://localhost:8083/actuator/health
```

## Architecture rules

- Each service is a separate Spring Boot executable JAR.
- Each service owns its database. No service reads another service's tables.
- Services communicate through APIs or events, not shared persistence.
- Shared modules under `shared/` may contain contracts and utilities, never JPA entities.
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
├── services/
│   ├── account-service/
│   ├── transaction-service/
│   └── ai-advisor-service/
├── shared/                          # Future shared contracts/libraries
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
mvn -pl services/account-service -am clean package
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
- `ai_advisor_db`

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
docker compose exec postgres createdb -U banking-system ai_advisor_db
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
startup. Account-service migrations live in
`account-service/src/main/resources/db/migration/` and are applied to the
database configured by `ACCOUNT_DB_URL`.

Hibernate runs with `ddl-auto: validate`, so it checks entities against the
migrated schema but never changes it. Schema changes require a new
`V<n>__<description>.sql` migration.

## Run services

Run each service in its own terminal:

```bash
mvn -pl services/account-service spring-boot:run
mvn -pl services/transaction-service spring-boot:run
mvn -pl services/ai-advisor-service spring-boot:run
```

Or run a built JAR:

```bash
java -jar services/account-service/target/account-service-0.0.1-SNAPSHOT.jar
```

Database URLs and credentials can be overridden with environment variables:

| Service | URL variable | Default |
| ------- | ------------ | ------- |
| Account | `ACCOUNT_DB_URL` | `jdbc:postgresql://localhost:5432/account_db` |
| Transaction | `TRANSACTION_DB_URL` | `jdbc:postgresql://localhost:5432/transaction_db` |
| AI Advisor | `AI_ADVISOR_DB_URL` | `jdbc:postgresql://localhost:5432/ai_advisor_db` |

Shared overrides:

- `DB_USERNAME`
- `DB_PASSWORD`

## Adding another service

1. Create the module under `services/`, for example `services/payment-service`.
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
    <relativePath>../../pom.xml</relativePath>
</parent>

<artifactId>payment-service</artifactId>
<packaging>jar</packaging>
```
