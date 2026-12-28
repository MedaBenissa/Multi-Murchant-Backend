# Payments · first extraction

The service is a standalone Spring Boot application. It has no dependency on the root business project.
The **Checkout and Orders API** in the monolith owns the order and stock transaction. The
**Payments Service** owns online payment attempts, reconciliation, capture and refund decisions.
The applications have separate databases and credentials.

## Delivery and recovery

The two messaging workers run the same [relay code](../../infrastructure/relay/relay.py) with
different credentials. Each polls its owner's outbox and forwards incoming messages to the
owner's authenticated endpoint. These are separate processes so the legacy API can keep its
existing HTTP and database dependencies.

| Diagram role | Compose service | Responsibility in checkout |
|---|---|---|
| Checkout and Orders API | `commerce` | Reserve stock, store the pending order and apply payment outcomes |
| Order Messaging Worker | `commerce-relay` | Publish requests and deliver outcomes to `POST /internal/v1/payment-outcomes` |
| Payment Messaging Worker | `payments-relay` | Deliver requests to `POST /internal/v1/operations` and publish outcomes |
| Payments Service | `payments` | Accept operations, process them in a background job and reconcile uncertain results |

```mermaid
sequenceDiagram
    participant O as Orders API
    participant A as Order worker
    participant Q as RabbitMQ
    participant B as Payment worker
    participant P as Payments
    Note over O,A: Order, stock and request committed together
    A->>Q: Publish payment.request.v1
    Q-->>A: Confirm publication
    A->>A: Mark request sent
    Q->>B: Deliver request
    B->>P: Submit operation over HTTP
    P-->>B: 202 after operation and inbox commit
    B-->>Q: Acknowledge request
    Note over P: Process charge and reconcile if uncertain
    Note over B,P: Result and outcome committed together
    B->>Q: Publish payment.outcome.v1
    Q-->>B: Confirm publication
    B->>B: Mark outcome sent
    Q->>A: Deliver outcome
    A->>O: Apply outcome over HTTP
    O-->>A: 204 after order and inbox commit
    A-->>Q: Acknowledge outcome
```

Publisher confirmation and consumer delivery can overlap. A broker confirmation lets the
publisher mark the outbox row sent. A consumer acknowledgement lets RabbitMQ remove a delivery.
If the receiving API is unavailable, the worker confirms publication to a retry queue or dead-letter
queue before acknowledging the original delivery.

An immediate payment decision would require a different checkout contract. An order
orchestrator could commit the pending order and reservation, call Payments with a short
deadline and return the result if available. A timeout would still require a pending response
and reconciliation by operation ID. A saved request alone cannot tell us whether money moved.

## Run locally

Run `docker compose up --build` at the repository root. Check
`http://127.0.0.1:18081/actuator/health`. Run `python3 tests/payments_demo.py` in another terminal.
The script changes the simulator mode and restarts the local broker and API. Run it against a disposable
demo only. It adds orders and consumes two units per successful run. Use `docker compose down` to stop.
Named volumes retain the demo databases, provider, broker and generated credentials.

The public demo supports checkout at `POST /api/public/storefronts/demo/orders`. Provide a fresh
canonical UUID in `Idempotency-Key` for each purchase. Retain the same UUID and body for retries.

```json
{
  "customerName": "Demo",
  "customerEmail": "shopper@example.invalid",
  "customerPhone": "+218910000000",
  "paymentMethod": "EzonePay",
  "items": [{"productId":10001,"quantity":1}]
}
```

The 201 receipt represents a created order with pending payment. The fake auto-processes the payment.
There is no hosted redirect. Poll `GET /api/public/storefronts/demo/orders/{id}/access` with
`X-Order-Access-Token` from the receipt. Treat the response as private. Replays return the original
encrypted-at-rest receipt. Different details under the same key return 409.

The existing authenticated merchant routes use Clerk. The isolated demo does not issue merchant JWTs.
With the bridge enabled, online subscription starts require the same UUID header convention.
Owners and admins use `POST /api/v1/merchants/{merchantId}/orders/{orderId}/refunds` with
`{"amount":3.50}` and an independent UUID. Acceptance returns 202. Only confirmed full refunds
project Refunded onto the order. A refund alone never recycles a code or restocks a shipped item.

## Transaction boundaries

1. Checkout locks and rechecks stock, stores the order, encrypted receipt and command in one transaction.
   The original UUID travels to the provider. Merchant-scoped operation keys also guard refunds.
2. The relay claims one row with SKIP LOCKED, commits the lease, publishes a persistent message with
   mandatory routing and confirms, then conditionally sets sent_at. A lost confirmation can cause replay.
3. Payments stores the request hash, key, initial HTTP result, operation and inbox receipt together.
   A unique capture per merchant, subject and subject ID prevents a second charge under a different key.
   A refund locks the capture and counts pending, unknown, review and successful amounts against the cap.
4. The worker commits UNKNOWN and a fenced lease before HTTP. A crash or timeout leads to a lookup by
   stable reference. The simulator retains authoritative records beyond restarts. Only an authoritative
   ABSENT permits re-sending with the original key. A live adapter must verify the provider's lookup and
   key retention guarantees before enabling equivalent behavior.
5. The final state and outcome event commit together. The commerce inbox and order update share their
   transaction. A positive HTTP result is required before the relay acknowledges. Consumer failures go
   through 2, 8 and 30 second retry queues, then a durable .dead queue. Delivery is at least once.

| Failure | User-visible behavior | Recovery |
|---|---|---|
| RabbitMQ or Payments unavailable | Checkout remains pending | The outbox retains unsent work. Inspect retries and dead letters after recovery. |
| Provider commits but reply is lost | Pending, stock stays held | Query the provider ledger before retrying. |
| Definitive decline | Failed payment and cancelled order | Restore physical stock and release reserved codes once. |
| Repeated unresolved attempts | Awaiting review after 12 attempts | Keep funds and stock reserved. Investigate before manual resolution. |
| API unavailable while settling | Last recorded status until delivery | Retry and inspect the dead-letter queue. |
| Database unavailable | No successful acceptance before commit | Retry the same logical operation with the same UUID. |

`docker compose logs -f commerce-relay payments-relay payments` shows correlation IDs, queue backlog,
oldest unsent age, dead-letter counts and operation status. The protected Payments endpoints are
`POST /internal/v1/operations`, `GET /internal/v1/operations/{merchant}/{key}` and
`GET /internal/v1/monitor`. The latter reports breaker state, oldest operations and pending events.
The commerce callback is `POST /internal/v1/payment-outcomes`. See the [v1 schema](../../contracts/payment-v1.schema.json).
Internal credentials are generated into local volumes. This demo uses a private Docker network and
bearer credentials. Before non-local deployment, provision managed secrets, TLS and per-route broker ACLs.

## Cutover and rollback

Use the Compose stack with new synthetic data. Keep `PAYMENT_BRIDGE_ENABLED` off for existing deployments
until outstanding payments are reconciled. The eight import tables preserve historical financial records
in Payments. The migration does not make old hosted links executable in the fake provider.

For an offline rehearsal, stop writers, take snapshots and provision an empty Payments database with
the service Flyway migrations. Run `migration/import_payments.py` with psycopg 3 and protected
`OFFLINE_SOURCE` and `OFFLINE_TARGET` libpq DSNs. Use a read-only source. The tool copies explicitly
named columns in a repeatable-read snapshot and a single destination transaction, checks counts,
advances sequences and refuses a nonempty destination. Keep the original credentials and storage keys
separate. Reconcile unresolved intents, retain proof objects and verify financial totals by currency.
Do not start old and new payment writers for the same orders.

Commerce still retains local manual-payment and subscription projections, provider settings, historical
webhooks and bank proof handling. The migration prepares their data for cutover. Retiring those handlers
and validating legacy pending records remain separate from this sandbox review. Rollback before new
writes restores original routing and snapshots. After new writes, reconcile monetary effects and import
the delta before switching back. Never assume a Git checkout reverses external effects.

## Verification and interview questions

Run `./gradlew test bootJar`. For the concurrent ledger suite set LEDGER_TEST_URL to a disposable
jdbc:postgresql://127.0.0.1:PORT/DB URL without query parameters and supply PGUSER and PGPASSWORD.
CI also runs the Compose demo, simulator tests and synthetic offline import. No benchmarks are claimed.

- Why commit UNKNOWN before sending a request?
- What happens if a worker receives a confirm but crashes before updating sent_at?
- How does a pending partial refund affect the next refund's available balance?
- Why must a payment timeout keep the stock reservation alive?
