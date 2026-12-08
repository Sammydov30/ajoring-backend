# AjoRing API

The backend for AjoRing - a cooperative microfinance bank. A **modular monolith**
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
├── shared/          common kernel: config · error · event · security · storage · web
│                    (features depend on it; it never depends on a feature)
├── auth/            users, BCrypt, JWT access + refresh, roles, Google sign-in
├── member/          registration, profile, KYC documents, admin approval
├── account/         accounts (NUBAN + check digit), balances, statements
├── ledger/          double-entry postings; the ONLY writer of balances
├── idempotency/     exactly-once handling for retried writes
├── loan/            products, applications, guarantors, schedule, repayments
├── withdrawal/      member requests, auto/straight-through vs maker-checker queue
├── payments/        gateway funding (Paystack · Flutterwave · Monnify) + webhooks
├── notification/    in-app feed, admin broadcasts, Expo + Web (VAPID) push
├── settings/        runtime-configurable flags (SettingKey registry)
├── report/          member/loan portfolio, trial balance, CSV export
└── audit/           immutable audit log + viewer
```

`account` and `ledger` are one tightly-coupled core (the ledger posts against
accounts); every other slice stays cycle-free. This is enforced, not just
documented — see `ArchitectureTest`.

## Design decisions worth knowing

- **Double-entry ledger.** Every money movement is balanced debits/credits via
  `LedgerService.post`. Member accounts can never go negative; balances change
  only through the ledger, under pessimistic locks taken in id order.
- **Idempotency.** Writes accept an `Idempotency-Key`; a replay returns the first
  result instead of acting twice.
- **Maker-checker.** State transitions (loan approval, withdrawal approval) require
  a different actor than the one who initiated; enforced in the entities + `@PreAuthorize`.
- **RFC 9457 errors.** Every failure is a ProblemDetail with a stable `code`.
- **Webhooks verify signatures.** Gateway callbacks check the provider's HMAC/hash
  before crediting, credit once (row lock + PENDING→SUCCESS guard + amount match).
- **Boundary test.** `ArchitectureTest` (ArchUnit) keeps the modular monolith honest:
  slices free of cycles, controllers depended on by nobody, shared kernel feature-free,
  constructor injection only.

## Configuration & credentials

Everything runs in a local sandbox with no external keys. Credentialed features
stay inert until configured (via env vars in `.env`):

| Feature | Enable with | Cost |
|---|---|---|
| Payment funding | `app.payments.<gateway>.*` + `payments.active_gateway` setting | free sandbox keys |
| Web push (VAPID) | `APP_PUSH_WEB_ENABLED=true` + `APP_WEBPUSH_PUBLIC_KEY` / `APP_WEBPUSH_PRIVATE_KEY` | free (`npx web-push generate-vapid-keys`) |
| Mobile push (Expo) | on by default; needs an EAS project id in the app + a dev build | free |
| Google sign-in | `APP_GOOGLE_CLIENT_ID` (apps read it from `/api/v1/auth/google/config`) | free OAuth client id |
| iOS push (APNs) | Apple Developer account | $99/yr |

## Conventions

- Layering: `Controller → Service → Repository → Entity`; never skip or reverse.
- Constructor injection only. No field injection. No code duplication.
- Money is `NUMERIC(19,2)` / `BigDecimal`, serialized as string decimals with a currency.
- Errors use RFC 9457 ProblemDetail with a stable machine-readable `code`.
- The `ledger` module is the only one allowed to change account balances.
- Commits and PRs carry **no** co-author / generated-by trailers.

## Roles

`MEMBER` · `TELLER` · `LOAN_OFFICER` · `ADMIN` · `AUDITOR`. Members use the web and
mobile apps; staff roles use the admin console. Authorization is enforced on
service methods with `@PreAuthorize`, not just at the controller.

## Status

Backend is **feature-complete** through the blueprint build programme (milestones
0–7) plus the post-blueprint backlog: withdrawals, gateway funding, notifications
& push, and Google sign-in. Milestone 9's boundary test is green.

**Remaining:** milestone 8 (Ship — prod Dockerfile, reverse proxy + HTTPS, secrets,
backups/restore drill, runbook). Known limitations: push and gateways need live
keys to exercise end-to-end; load testing not yet run.
