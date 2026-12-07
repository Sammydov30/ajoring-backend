# AjoRing API

The backend for AjoRing — a cooperative microfinance bank. A **modular monolith**
built on Spring Boot: one deployable application with strict module boundaries.
All clients (member web, admin, mobile) call this single API.

> This folder is its own git repository, versioned and deployed independently.
> See the design docs in the grouping folder: `../docs/BACKEND_BLUEPRINT.md` and
> `../docs/PROJECT_VISION.md`.

## Stack

Java 21 · Spring Boot 3.4 · PostgreSQL 17 · Redis 7 · Flyway · Docker

## Run it

```bash
cp .env.example .env        # change the secrets for anything beyond local dev
docker compose up --build   # starts Postgres, Redis, and the API
```

Then:

- API base path: `http://localhost:8080/api/v1`
- Swagger UI: http://localhost:8080/swagger-ui.html
- OpenAPI JSON (clients generate from this): http://localhost:8080/v3/api-docs
- Health: http://localhost:8080/actuator/health

### Local development (app outside Docker)

Run just the infrastructure in Docker and the app from your IDE / Maven with the
`dev` profile (the default):

```bash
docker compose up postgres redis
./mvnw spring-boot:run
```

## Build & test

```bash
./mvnw verify     # unit + integration tests; Testcontainers starts a real PostgreSQL
```

Coverage report: `target/site/jacoco/index.html`.

## Project layout (package by feature)

```
com.ajoring.api
├── AjoRingApplication
└── shared/
    ├── config/   OpenApiConfig
    ├── error/    GlobalExceptionHandler · ErrorCode · BusinessException (+ subclasses)
    └── web/      RequestIdFilter · PageResponse
```

Feature modules (`auth`, `member`, `account`, `ledger`, `transfer`, `loan`,
`notification`, `audit`) are added per the build programme in the blueprint.

## Conventions

- Layering: `Controller → Service → Repository → Entity`; never skip or reverse.
- Constructor injection only. No field injection. No code duplication.
- Money is `NUMERIC(19,2)` / `BigDecimal`, serialized as string decimals with a currency.
- Errors use RFC 9457 ProblemDetail with a stable machine-readable `code`.
- The `ledger` module is the only one allowed to change account balances.
- Commits and PRs carry **no** co-author / generated-by trailers.

## Status

**Milestone 0 (skeleton).** Spring Boot app, Docker Compose (Postgres + Redis),
Flyway, global error handling, OpenAPI, Actuator health, and CI are in place.
Next: milestone 1 — auth (users, BCrypt, JWT access + refresh, roles).
