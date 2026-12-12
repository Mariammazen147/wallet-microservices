# Interview notes: wallet-microservices

My notes for explaining this project in an interview. They cover the whole transfer flow, the core ideas in plain words, the hard parts, and the questions I'm likely to get.

---

## 1. How a transfer flows, end to end

Example: Mariam (user 1) sends 250 EGP to Omar (user 2).

1. **Client → gateway.** The app sends `POST /api/transfers` with `Authorization: Bearer <jwt>`, an `Idempotency-Key: rent-2026-12` header and the body `{"receiverId":2,"amount":250.00}`.
2. **Gateway** (`api-gateway/.../security/JwtAuthenticationFilter.java`).
   - Removes any `X-User-Id` / `X-User-Kyc` header the client sent.
   - Checks the JWT signature and expiry.
   - Adds `X-User-Id: 1` and `X-User-Kyc: UNVERIFIED`, taken from the token.
   - The rate limiter (`RateLimitFilter`) takes one token from user 1's bucket; if the bucket is empty, the client gets `429`.
   - The request is then routed to transfer-service.
3. **transfer-service** (`TransferService.createTransfer`).
   1. Computes a SHA-256 "fingerprint" of the body.
   2. Looks up `(senderId=1, idempotencyKey=rent-2026-12)`.
      - Found with the same fingerprint → return the stored transfer (`200`, `Idempotent-Replayed: true`). No money moves.
      - Found with a different fingerprint → `422 IDEMPOTENCY_KEY_REUSED`.
   3. Rejects sending money to yourself.
   4. Checks the daily limit (`DailyLimitChecker`): today's PENDING + COMPLETED total + 250 must stay within 5,000 EGP for an unverified user. "Today" starts at midnight Cairo time.
   5. Saves the transfer as `PENDING`. The unique constraint on `(sender_id, idempotency_key)` means that if two identical requests race, only one row gets in; the loser reads the winner and returns it.
4. **Saga** (`TransferSaga.process`). transfer-service calls wallet-service's internal API:
   1. `POST /internal/transfers/{id}/debit` → ledger: **DEBIT** Mariam 250, **CREDIT** TRANSFER_CLEARING 250.
      - On a `4xx` (e.g. `INSUFFICIENT_FUNDS`), nothing moved → `FAILED`.
   2. `POST /internal/transfers/{id}/credit` → ledger: **DEBIT** TRANSFER_CLEARING 250, **CREDIT** Omar 250 → `COMPLETED`.
   3. If the credit fails (e.g. Omar has no EGP wallet): `POST /internal/transfers/{id}/refund` → ledger: **DEBIT** TRANSFER_CLEARING 250, **CREDIT** Mariam 250 → `FAILED` with the reason. This is the **compensation**.
5. **wallet-service** (`WalletService`, `LedgerService`). Each step runs in its own DB transaction, which:
   - updates the cached wallet balance (protected by `@Version`), and
   - inserts one `ledger_transactions` row plus two `ledger_entries` rows.

   Each step has a unique reference (`TRF-<id>-DEBIT`, `TRF-<id>-SETTLEMENT`), so calling it twice does nothing the second time.
6. **Event.** transfer-service publishes `TransferCompleted` (or `TransferFailed`) to the `transfer-events` Kafka topic, keyed by the transfer id.
7. **notification-service** (`TransferEventListener` → `NotificationService`).
   - Saves "You sent 250.00 EGP…" for Mariam and "You received…" for Omar, then "emails" them (log stub).
   - If something throws, the event is retried 3 times, 1 second apart, then moved to `transfer-events.DLT`.
   - A redelivered event is ignored thanks to the unique `(event_id, user_id)`.
8. The client receives `201 Created` with the transfer (`status: COMPLETED`).

If transfer-service crashes in the middle, the transfer stays `PENDING`. `PendingTransferRecovery` runs every 30 seconds, picks up transfers that have been PENDING for more than 1 minute, and runs the saga again. That is safe because every step is idempotent.

---

## 2. The core ideas, simply

**Idempotency.** Doing something twice has the same effect as doing it once. Networks fail: the app sends "pay 250", the response times out, the app retries. Without idempotency, the user pays twice. The client sends a unique `Idempotency-Key` per payment; the server stores it with the result and, on a retry, returns the stored result instead of paying again. I also store a hash of the body, so the same key can't be reused for a different payment by mistake.

**Optimistic locking.** Two requests read a wallet with balance 100 at the same time. Each adds 50 and saves 150; the correct result is 200. That is a *lost update*. With `@Version`, every UPDATE says `... WHERE id = ? AND version = ?` and increments the version. The second save finds the version changed, updates 0 rows, and Hibernate throws `OptimisticLockingFailureException`. I retry the whole operation (up to 3 times) with fresh data. It's "optimistic" because we don't lock anything in advance; we just detect the conflict at the end. That's cheap when conflicts are rare.

**Double-entry ledger.** Money is never created or destroyed, only moved. Every movement is written as two entries: a debit on one account and an equal credit on another, so total debits always equal total credits. A balance is just "credits − debits" of an account's entries. Even top-ups have two sides: the user's wallet is credited and a system `CASH` account is debited. The ledger is append-only: I never update or delete entries. Mistakes are fixed with new entries (like the refund), which gives a full audit trail.

**Saga.** A business transaction spread over several services (or several local transactions), where each step commits on its own. There is no global rollback, so every step that can fail later needs a *compensating action* that undoes it in business terms. My debit's compensation is the refund. Mine is an *orchestrated* saga: one coordinator (`TransferSaga`) calls each step in order. The other style is *choreography*, where services react to each other's events.

**Kafka.** A distributed, durable log of messages. Producers append messages to a *topic*; consumers read them at their own pace and remember their position (*offset*). A topic is split into *partitions*. Order is kept within a partition, so I use the transfer id as the key, which keeps all events of one transfer in order. Delivery is *at-least-once*: a consumer can see a message twice, which is why the consumer is idempotent. A *dead-letter topic* is where messages go after they keep failing, so one bad message doesn't block everything behind it.

---

## 3. Why microservices here, and the downsides

**Why**
- Clear ownership: wallet-service owns the money and the ledger, transfer-service owns the transfer workflow, notification-service owns messaging. Each has its own database, so no one can change another service's tables behind its back.
- Independent scaling: notifications can lag or be scaled separately without slowing payments.
- Failure isolation: if notification-service or email is down, transfers still work. Events wait in Kafka.
- It's how fintech backends are often organised, so it lets me show the real problems: idempotency across the network, sagas, eventual consistency.

**Downsides (I would say these honestly)**
- Much more complex than one Spring Boot app: 5 deployables, network calls, Kafka, several databases.
- No ACID transaction across services. I need sagas and compensation, and there are "in-between" states (PENDING, money in clearing).
- Harder debugging: a request crosses several services. Distributed tracing would be needed (I don't have it yet).
- Eventual consistency: the notification appears shortly after the transfer, not in the same transaction.
- For a small team or an MVP, a **modular monolith** would honestly be the better start. Here, the money movement would then be one local transaction.

---

## 4. The hardest parts (and where they are)

1. **Making credit and refund mutually exclusive.**
   - File: `wallet-service/.../service/WalletService.java` (`creditForTransfer`, `refundTransfer`).
   - Problem: if the credit call times out, transfer-service doesn't know whether it happened. If it refunds blindly and the credit *had* happened, the money exists twice.
   - Solution: credit and refund use the **same** ledger reference (`TRF-<id>-SETTLEMENT`), and the reference column is unique. The database allows only one of them. When the refund finds the credit already there, it answers `409 TRANSFER_ALREADY_CREDITED`, and the saga marks the transfer COMPLETED instead.
2. **Idempotency under concurrency.**
   - File: `transfer-service/.../service/TransferService.java`.
   - Problem: checking "does this key exist?" and then inserting is a race when two identical requests arrive together.
   - Solution: the unique constraint `(sender_id, idempotency_key)` is the real guard. The loser catches `DataIntegrityViolationException`, reads the winner, and returns it as a replay.
   - The fingerprint makes `100` and `100.00` equal (`stripTrailingZeros`).
3. **Optimistic locking with retries, and the "hot account" problem.**
   - Files: `wallet-service/.../service/WalletService.java` (`withRetry`, which uses `TransactionTemplate` so each attempt is a fresh transaction) and `LedgerService.java`.
   - Every operation also touches a system account (CASH or CLEARING). If those had a cached balance with `@Version`, *every* request in the system would fight over the same row.
   - Solution: system accounts have no cached balance; their balance is derived from the ledger only.
   - `WalletServiceIntegrationTest.concurrentTopUpsNeverLoseAnUpdate` shows real conflicts being retried, with the final balance exactly matching the successful requests.
4. **Retry and dead-letter handling in the consumer.**
   - File: `notification-service/.../config/KafkaConsumerConfig.java`.
   - Problem: separate *temporary* failures (retry them) from *permanent* ones like bad JSON (don't waste retries), and make retries safe.
   - Solution: the DB insert and the email happen in one transaction, so a failed email rolls back the insert, and the unique `(event_id, user_id)` stops duplicates.
   - `NotificationKafkaIntegrationTest` tests all of this against a real embedded broker.

---

## 5. Likely interview questions (with short answers)

**1. What happens if the client retries a transfer after a timeout?**
It sends the same `Idempotency-Key`. transfer-service finds the stored transfer for that sender and key, checks that the body hash matches, and returns it with `200` and `Idempotent-Replayed: true`. No wallet call is made. If two copies arrive at the same moment, the unique constraint lets one insert win; the other returns the winner.

**2. Why `BigDecimal` and not `double`?**
`double` is binary floating point and can't represent 0.1 exactly, so `0.1 + 0.2 != 0.3`. With money, rounding errors add up and the books stop balancing. `BigDecimal` is exact decimal arithmetic. I compare with `compareTo` (not `equals`, which also compares scale) and store `NUMERIC(19,2)`.

**3. Optimistic vs pessimistic locking: why optimistic here?**
Pessimistic (`SELECT ... FOR UPDATE`) locks the row while you work, so others wait. That's safe, but it reduces throughput and can deadlock. Optimistic doesn't lock; it detects conflicts at commit with the version column and retries. Conflicts on one user's wallet are rare, so optimistic fits. For a very hot row, pessimistic locking or a queue can be better.

**4. How do you guarantee the ledger is correct?**
- Every posting is built with a debit and an equal credit and checked (`LedgerTransaction.assertBalanced`) before saving, in the same DB transaction as the balance update.
- The DB has `CHECK` constraints (amount > 0, user balance ≥ 0) and a unique reference.
- `LedgerVerificationService` checks that total debits = total credits per currency and that each cached balance equals its ledger balance. It's exposed as `/internal/ledger/verify` and as a health indicator.

**5. What if wallet-service is down during a transfer?**
- If the debit call fails with an unknown outcome, the saga tries a refund. If the debit never happened, the refund says `TRANSFER_NOT_DEBITED` and the transfer is FAILED.
- If the refund also can't reach wallet-service, the transfer stays PENDING, and the recovery job retries the saga every 30 seconds.
- Because each step is idempotent, re-running never moves money twice.

**6. Why does the event publishing happen after saving? What could go wrong?**
If the service crashes between saving COMPLETED and sending to Kafka, the event is lost (no notification). The proper fix is the **transactional outbox**: write the event into an `outbox` table in the same DB transaction as the status change, and have a separate relay (or Debezium CDC) publish it to Kafka. I documented this as a known gap.

**7. How does the notification consumer handle duplicates and failures?**
- Kafka is at-least-once, so the same event can come twice. A unique `(event_id, user_id)` plus an `exists` check makes the consumer idempotent.
- Failures are retried by `DefaultErrorHandler` with a `FixedBackOff`, then sent to `transfer-events.DLT` by `DeadLetterPublishingRecoverer`.
- Invalid JSON is marked not-retryable and goes straight to the DLT.

**8. How is authentication done across services?**
- user-service issues an HS256 JWT. Only the gateway validates it.
- The gateway strips client-sent identity headers and adds `X-User-Id` / `X-User-Kyc` from the token. The services trust those headers because they are only reachable through the gateway (private network; there's no route to `/internal/**`).
- In production I'd add mTLS or a service mesh so the internal network itself is authenticated, and possibly asymmetric keys (RS256 + JWKS) so only user-service can sign tokens.

**9. How do daily limits work, and are they race-free?**
- Before saving, I sum today's PENDING + COMPLETED transfers (FAILED ones don't count) since midnight Africa/Cairo, add the new amount, and compare with the limit for the currency and KYC level.
- It's not fully race-free: two transfers at the same instant could both pass. The fix is a `daily_usage(user, day, total, version)` row updated with optimistic locking in the same transaction that creates the transfer.

**10. Why a clearing account instead of moving money directly from sender to receiver?**
The two steps happen in separate calls (the saga). Between them, the money has to be *somewhere* in the books. The clearing account holds it, so the ledger is balanced after every single step. It also makes it obvious if something is stuck: a non-zero clearing balance means unfinished transfers.

**11. How did you test the Kafka parts without a real cluster?**
With `@EmbeddedKafka` from spring-kafka-test, which starts an in-memory broker inside the test JVM.
- On the producer side: retrying a request produces exactly one event, with the right key and JSON.
- On the consumer side, I tested:
  - the happy path;
  - duplicate delivery;
  - a temporary failure that succeeds on retry (a Mockito spy throws once);
  - a poison message and a permanent failure, both ending up in the DLT.

  Awaitility waits for the asynchronous results.

**12. How do services communicate, and why both HTTP and Kafka?**
- **HTTP (synchronous)** when I need an answer right now to continue: "did the debit succeed?"
- **Kafka (asynchronous)** for "something happened" facts that other services react to in their own time: notifications. This means notification-service can be down without breaking payments.

---

## 6. Things I'd improve next

- **Transactional outbox** for Kafka events, so an event is never lost when the service crashes right after a commit.
- **Atomic daily limits** with a per-user daily usage row and optimistic locking.
- **Resilience4j** in `WalletClient`: a circuit breaker plus timeouts per call, with retries only where the call is idempotent (it is, so retries are safe).
- **Distributed tracing** (Micrometer Tracing + OpenTelemetry, Zipkin/Jaeger) and correlation ids in logs, to follow one transfer across services.
- **Redis-based rate limiting** so it works with several gateway instances.
- **Testcontainers** with real PostgreSQL and Kafka in CI, to catch differences from H2.
- **Security hardening**: RS256 with key rotation, refresh tokens, roles (admin endpoints for KYC review and ledger reports), and mTLS between services.
- **Reconciliation job and alerts**: run the ledger verification nightly, and alert on a non-zero clearing balance or new DLT messages, with a tool to replay DLT messages.
- **Pagination with cursors** for statements and transfer history, and partitioning the ledger table by month once it grows.
