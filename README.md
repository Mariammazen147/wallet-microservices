# wallet-microservices

A digital wallet backend built as Spring Boot microservices: users register and log in, open EGP/USD wallets, top up, withdraw and send money to each other. The focus is on the parts that matter when real money moves. Every balance change is recorded in a **double-entry ledger**. **Optimistic locking** prevents lost updates. **Idempotency keys** mean a retried request never charges twice. A **saga with compensation** refunds the sender if the credit step fails. **Kafka events** drive notifications, with retries and a dead-letter topic.

## Features

**API gateway**
- One public entry point (Spring Cloud Gateway). The JWT is validated here, once.
- Removes any `X-User-Id` / `X-User-Kyc` headers a client sends, then sets them from the verified token, so nobody can act as another user.
- In-memory token-bucket rate limiting: per user when logged in, per IP otherwise (protects login). Returns `429` with `Retry-After`.
- No route to `/internal/**`, so service-to-service endpoints are not reachable from outside.

**user-service**
- Register / login. Passwords are hashed with BCrypt. Login returns a signed JWT (HS256) with the user id and KYC status.
- KYC status (`UNVERIFIED` → `VERIFIED`). The KYC endpoint is a stub that checks the structure of an Egyptian national ID (century digit, birth date, governorate code) and stores only the last 4 digits.

**wallet-service**
- One wallet per user and currency (EGP by default, USD supported). Amounts are `BigDecimal`, `NUMERIC(19,2)`.
- **Double-entry ledger**: every movement is a ledger transaction with a debit entry and an equal credit entry. Top-ups and withdrawals post against a system `CASH` account; transfers pass through a `TRANSFER_CLEARING` account.
- **Optimistic locking** (`@Version`) on wallets, with up to 3 retries on conflict. A concurrency test proves no update is lost.
- Idempotent postings: each ledger transaction has a unique `reference`. Top-up and withdraw accept an optional `Idempotency-Key`.
- Statement endpoint that recomputes the balance from the ledger. `/internal/ledger/verify` and a `ledger` health indicator check that debits = credits and that every cached balance matches the ledger.
- Database guards: a user balance can never be negative (`CHECK` constraint), and a transfer can be credited **or** refunded, never both (they share one unique "settlement" reference).

**transfer-service**
- P2P transfers with a required `Idempotency-Key` header. The same key with the same body returns the stored transfer (`200`, `Idempotent-Replayed: true`) without moving money. The same key with a different body gets `422`. Concurrent duplicates are resolved by a unique constraint.
- Daily limits per currency and KYC level (EGP: 5,000 unverified / 60,000 verified, configurable). The day starts at midnight Africa/Cairo time.
- States `PENDING` → `COMPLETED` / `FAILED`, with the failure reason (e.g. `INSUFFICIENT_FUNDS`, `WALLET_NOT_FOUND`).
- **Saga**: debit sender → credit receiver; if the credit fails, the sender is refunded (compensation). A scheduled recovery job finishes transfers stuck in `PENDING`. This is safe because every wallet step is idempotent.
- Publishes `TransferCompleted` / `TransferFailed` events to Kafka, keyed by transfer id.

**notification-service**
- Kafka consumer that records a notification per user and "sends" it through an email stub (logs it).
- Idempotent consumer: a duplicate event never notifies twice (unique `(event_id, user_id)`).
- Retry with a fixed back-off (3 retries by default), then the message goes to the dead-letter topic `transfer-events.DLT`. Invalid messages skip retries.

**Everywhere**
- PostgreSQL database per service, Flyway migrations, Spring Data JPA, Bean Validation.
- One error JSON format in every service (and the gateway):
  `{"timestamp", "status", "error", "code", "message", "path", "fieldErrors"}`.
- springdoc OpenAPI / Swagger UI per service, and Actuator health with liveness/readiness probes.
- Dockerfiles (multi-stage, non-root) and docker-compose (PostgreSQL + Kafka in KRaft mode + all services).
- 116 automated tests, JaCoCo coverage reports, GitHub Actions CI.

## Architecture

```mermaid
flowchart LR
    client([Client / mobile app])

    subgraph public[" "]
        gw[api-gateway :8080<br/>JWT check, rate limit, routing]
    end

    subgraph services[Private network]
        us[user-service :8081]
        ws[wallet-service :8082]
        ts[transfer-service :8083]
        ns[notification-service :8084]
    end

    kafka[(Kafka - KRaft<br/>transfer-events<br/>transfer-events.DLT)]

    udb[(user_db)]
    wdb[(wallet_db)]
    tdb[(transfer_db)]
    ndb[(notification_db)]

    client -->|HTTPS + Bearer JWT| gw
    gw -->|/api/auth, /api/users| us
    gw -->|/api/wallets| ws
    gw -->|/api/transfers| ts
    gw -->|/api/notifications| ns

    ts -->|"HTTP /internal: debit, credit, refund"| ws
    ts -->|TransferCompleted / TransferFailed| kafka
    kafka --> ns

    us --- udb
    ws --- wdb
    ts --- tdb
    ns --- ndb
```

How a transfer moves money (details in [docs/INTERVIEW_NOTES.md](docs/INTERVIEW_NOTES.md)):

```mermaid
sequenceDiagram
    participant C as Client
    participant G as Gateway
    participant T as transfer-service
    participant W as wallet-service
    participant K as Kafka
    participant N as notification-service

    C->>G: POST /api/transfers (JWT, Idempotency-Key)
    G->>T: + X-User-Id, X-User-Kyc
    T->>T: replay check, daily limit, save PENDING
    T->>W: debit (sender -> CLEARING)
    T->>W: credit (CLEARING -> receiver)
    alt credit failed
        T->>W: refund (CLEARING -> sender)
        T->>T: FAILED
    else
        T->>T: COMPLETED
    end
    T-->>K: TransferCompleted / TransferFailed
    T-->>C: 201 + transfer
    K-->>N: event (retry, then DLT)
```

## Tech stack

Java 21 · Spring Boot 3.5 · Spring Cloud Gateway (2025.0) · Spring Data JPA / Hibernate · PostgreSQL 16 · Flyway · Apache Kafka (KRaft) + Spring for Apache Kafka · JJWT · BCrypt · springdoc-openapi · Spring Boot Actuator · JUnit 5 · Mockito · AssertJ · MockMvc / WebTestClient · `@DataJpaTest` with H2 · EmbeddedKafka · Awaitility · JaCoCo · Docker / docker compose · GitHub Actions · Maven multi-module

## Quick start

### Option 1: everything in Docker

Requirements: Docker with Compose v2.

```bash
docker compose up --build
# gateway:  http://localhost:8080
```

Only the gateway is public. Each service is also bound to `127.0.0.1` on its own port so you can open its Swagger UI during development:

| Service | Swagger UI |
|---|---|
| user-service | http://localhost:8081/swagger-ui.html |
| wallet-service | http://localhost:8082/swagger-ui.html |
| transfer-service | http://localhost:8083/swagger-ui.html |
| notification-service | http://localhost:8084/swagger-ui.html |

Set `JWT_SECRET` (at least 32 characters) in your environment for anything beyond local development.

### Option 2: services on your machine, infrastructure in Docker

Requirements: JDK 21, Maven 3.9+, Docker.

```bash
docker compose up -d postgres kafka

# in separate terminals (defaults point to localhost:5432 / localhost:9092)
mvn -pl user-service spring-boot:run
mvn -pl wallet-service spring-boot:run
mvn -pl transfer-service spring-boot:run
mvn -pl notification-service spring-boot:run
mvn -pl api-gateway spring-boot:run
```

## API examples (through the gateway)

The responses below are real output from a local run of all five services.

```bash
G=http://localhost:8080

# 1. Register two users
curl -s -X POST $G/api/auth/register -H 'Content-Type: application/json' \
  -d '{"email":"mariam@example.com","fullName":"Mariam Mazen","password":"Passw0rd!"}'
# {"id":1,"email":"mariam@example.com","fullName":"Mariam Mazen","kycStatus":"UNVERIFIED",...}
curl -s -X POST $G/api/auth/register -H 'Content-Type: application/json' \
  -d '{"email":"omar@example.com","fullName":"Omar Ali","password":"Passw0rd!"}'

# 2. Log in (copy accessToken)
curl -s -X POST $G/api/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"mariam@example.com","password":"Passw0rd!"}'
TOKEN=...   # Mariam's token
TOKEN_B=... # Omar's token (same call with his email)

# 3. Open EGP wallets (the currency defaults to EGP)
curl -s -X POST $G/api/wallets -H "Authorization: Bearer $TOKEN"
curl -s -X POST $G/api/wallets -H "Authorization: Bearer $TOKEN_B"

# 4. Top up (the Idempotency-Key is optional here)
curl -s -X POST $G/api/wallets/EGP/top-up -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: topup-001' -d '{"amount":1000.00}'
# {"id":5,"userId":1,"currency":"EGP","balance":1000.00,...}

# 5. Send 250 EGP to user 2
curl -s -i -X POST $G/api/transfers -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: rent-2026-12' \
  -d '{"receiverId":2,"amount":250.00,"note":"rent share"}'
# HTTP/1.1 201 Created
# Idempotent-Replayed: false
# {"id":"154b2e01-...","status":"COMPLETED","amount":250.00,"currency":"EGP",...}

# 6. Retry the exact same request (e.g. the app timed out): no second charge
#    -> HTTP/1.1 200 OK, Idempotent-Replayed: true, same transfer id
# Same key with a different body:
#    -> 422 {"code":"IDEMPOTENCY_KEY_REUSED",...}

# 7. Failures are recorded, not hidden
#    amount larger than the balance  -> 201, "status":"FAILED","failureReason":"INSUFFICIENT_FUNDS"
#    receiver has no EGP wallet      -> 201, "status":"FAILED","failureReason":"WALLET_NOT_FOUND" (debit refunded)
#    over the daily limit            -> 422 {"code":"DAILY_LIMIT_EXCEEDED",
#                                        "message":"Daily limit of 5000.00 EGP exceeded (already sent today: 250.00 EGP)"}

# 8. Statement: entries plus a ledger check
curl -s "$G/api/wallets/EGP/statement?limit=5" -H "Authorization: Bearer $TOKEN"
# {"wallet":{...,"balance":750.00},"ledgerBalance":750.00,"balanceMatchesLedger":true,
#  "entries":[{"reference":"TRF-79cf...-SETTLEMENT","type":"TRANSFER_REFUND","direction":"CREDIT","amount":50.00,...},
#             {"reference":"TRF-79cf...-DEBIT","type":"TRANSFER_DEBIT","direction":"DEBIT","amount":50.00,...}, ...]}

# 9. Notifications created from the Kafka events
curl -s $G/api/notifications -H "Authorization: Bearer $TOKEN_B"
# [{"transferId":"154b2e01-...","channel":"EMAIL","message":"You received 250.00 EGP from user 1.",...}]

# 10. KYC (log in again afterwards so the new status is in your token)
curl -s -X POST $G/api/users/me/kyc -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"nationalId":"29901011234567"}'
# {"id":1,...,"kycStatus":"VERIFIED"}

# Without a token:
curl -s $G/api/wallets
# {"status":401,"error":"Unauthorized","code":"UNAUTHORIZED","message":"Missing, invalid or expired access token","path":"/api/wallets",...}
```

Ledger self-check (internal, called directly on wallet-service):

```bash
curl -s localhost:8082/internal/ledger/verify
# {"consistent":true,"totals":[{"currency":"EGP","totalDebits":1600.00,"totalCredits":1600.00}],"mismatches":[]}
```

## Running the tests

```bash
mvn verify
```

This runs 116 tests across the five modules and needs no Docker, database or Kafka installation:

| Kind | Examples |
|---|---|
| Unit (JUnit 5 + Mockito) | `TransferServiceTest` (idempotency, races), `TransferSagaTest` (compensation paths), `DailyLimitCheckerTest`, `LedgerServiceTest` (double entry, insufficient funds), `WalletServiceTest` (optimistic-lock retry) |
| Web slice (`@WebMvcTest`) | validation errors, error JSON, `Idempotent-Replayed` header |
| JPA slice (`@DataJpaTest`, H2 + real Flyway migrations) | `@Version` conflict, unique constraints, DB `CHECK` on negative balance |
| Integration (`@SpringBootTest`) | concurrent top-ups with no lost updates, credit/refund exclusivity, full register → login → KYC flow |
| Kafka (`@EmbeddedKafka`) | producer: one event per transfer even on retry; consumer: duplicates, retry after a temporary failure, poison message → DLT |
| Gateway (`WebTestClient` + stub backend) | header forwarding, 401, 429, `/internal` not routed |

Coverage reports (JaCoCo) are generated per module at `<module>/target/site/jacoco/index.html`. At the time of writing, line coverage is 88% overall.

Testcontainers is not used: the tests run on H2 (PostgreSQL mode) and an embedded Kafka broker so they work anywhere without Docker.

## Project structure

```
wallet-microservices/
├── pom.xml                      # parent: Spring Boot 3.5, Spring Cloud 2025.0, JaCoCo
├── docker-compose.yml           # postgres, kafka (KRaft), 5 services
├── docker/postgres/             # creates one database per service
├── api-gateway/                 # security/JwtAuthenticationFilter, ratelimit/TokenBucketRateLimiter
├── user-service/                # auth/ (register, login, JWT), api/ (profile, KYC), domain/
├── wallet-service/
│   └── src/main/java/.../wallet/
│       ├── domain/              # Wallet (@Version), LedgerTransaction, LedgerEntry, repositories
│       ├── service/             # LedgerService (posting), WalletService (retry, transfer steps), LedgerVerificationService
│       ├── api/                 # WalletController (public), InternalTransferController (/internal)
│       └── config/              # LedgerHealthIndicator
├── transfer-service/
│   └── src/main/java/.../transfer/
│       ├── service/             # TransferService (idempotency), TransferSaga, DailyLimitChecker, PendingTransferRecovery
│       ├── client/              # WalletClient (RestClient)
│       └── events/              # TransferEvent, TransferEventPublisher
├── notification-service/        # events/TransferEventListener, config/KafkaConsumerConfig (retry + DLT)
├── docs/INTERVIEW_NOTES.md
└── .github/workflows/ci.yml
```

Each service has `src/main/resources/db/migration` (Flyway) and the same `error/` package (`ApiError`, `GlobalExceptionHandler`).

## Design decisions and known limitations

- **Separate transfer-service.** It owns the transfer workflow (idempotency, limits, states, events); wallet-service owns the money. The price is a distributed workflow, handled with a saga and idempotent steps instead of a distributed transaction.
- **Event publishing is not transactional.** If Kafka is down right after a transfer is saved, the event is logged as failed and lost. The fix is the transactional outbox pattern (see the interview notes).
- **The daily limit check is not atomic.** Two transfers sent at exactly the same moment could both pass. A per-user daily-usage row with optimistic locking would close this.
- **Rate limiting is in memory**, so it is correct for a single gateway instance only (Redis for more).
- **KYC is a stub**, and the KYC status in a JWT only updates on the next login.

## License

[MIT](LICENSE) © 2026 Mariam Mazen
