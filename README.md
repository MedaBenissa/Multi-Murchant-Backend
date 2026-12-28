# Multi-Merchant Platform

Seven Java 26 and Spring Boot 4.1 microservices in one Gradle repository. Place an order,
race two refunds against the same capture, stop RabbitMQ and watch the original events arrive
after recovery. Each service owns a separate PostgreSQL database and login.

[API and event contracts](contracts/api-v1.md) · [Failure demo](tests/demo.py) ·
[Migration and review guide](docs/migration.md)

## Run locally

From the repository root with Docker Compose v2 and Linux containers, run

```sh
docker compose up --build
```

The first build downloads the JDK images and Gradle dependencies. The stack generates credentials
in named volumes and seeds two shops. Ports bind only to localhost. Local tests and demos use
a payment simulator, local shipment records, an ERP journal and a test mailbox. No live accounts,
card numbers or external emails are involved.

The demo operator token grants access to all test shops. Keep it private.

### Repeat the failure demonstration

In a second terminal run `python tests/demo.py` (or `python3 tests/demo.py`).
Use a disposable stack. The script creates orders, temporarily changes provider behavior and
stops containers. It checks all three pending deliveries for a confirmed order, restarts Orders,
brings RabbitMQ back, and checks inbox records and downstream effects by event ID. It also
forces a replay, races refunds, tests a lost payment response, kills Orders during an uncertain
payment, expires a hold and races two buyers for the last unit.

Stop with `docker compose down`. Named volumes retain data. Use a different Compose project
name for a clean run, keeping the same project name for the demo commands.

## Stored HTTP responses and safe retries

For each new order or refund, the client generates a UUID and sends it as the
`Idempotency-Key`. Orders saves the first HTTP status code and JSON receipt
(`id`, `operationId`, `state`) in PostgreSQL alongside the key and a hash of the request.

Suppose checkout saves a `202 Accepted` receipt with state `PAYMENT_PENDING`, but the
connection drops before the buyer receives it. The payment then succeeds and the order
is confirmed.

| Client action | Result |
|---|---|
| Retry the same POST with the same key and body | The original `202 Accepted` and `PAYMENT_PENDING` receipt. No second order is created. |
| Call `GET /api/v1/operations/{uuid}` with that key | The current state, now `CONFIRMED`. |
| Retry with the same key but a different quantity | `409 Conflict`. The original order stays unchanged. |

If identical requests arrive together, the first receipt saved wins. Use a fresh key for
each new purchase or refund. See the [API contract](contracts/api-v1.md) for request formats.

## Architecture

Solid arrows are synchronous HTTP. Dashed arrows show asynchronous delivery via RabbitMQ.
Each service has an embedded Java messaging worker. The shared [runtime](libraries/runtime)
contains transport, authentication and monitoring code. Business logic stays in the owning service.

```mermaid
flowchart TD
    Buyer["Storefront client"] -->|"Place order · check status"| Orders["Orders · saga coordinator"]
    Orders -->|"Check shop and currency"| Merchant["Merchants"]
    Orders -->|"Reserve, lock, confirm or release"| Stock["Catalog and Inventory"]
    Orders -->|"Capture, refund or look up"| Payments["Payments"]
    Payments -.->|"Payment outcome"| Broker["RabbitMQ"]
    Broker -.->|"Wake pending saga"| Orders
    Orders -.->|"Order and refund events"| Broker
    Broker -.->|"Confirmed orders"| Shipping["Shipping"]
    Broker -.->|"Invoices and credits"| ERP["ERP"]
    Broker -.->|"Mailbox deliveries"| Notify["Notifications"]
```

| Service | Port | Data it owns |
|---|---:|---|
| [Orders](services/orders) | 18081 | Checkout and refund workflows, client keys, receipts and recovery leases |
| [Merchants](services/merchants) | 18082 | Shop identity, availability and currency |
| [Catalog and Inventory](services/catalog) | 18083 | Products, prices, balances and expiring reservations |
| [Payments](services/payments) | 18084 | Financial operations, provider references, balances and reconciliation |
| [Shipping](services/shipping) | 18085 | Shipment and dispatch status per order |
| [ERP](services/erp) | 18086 | Invoices and credit entries keyed by operation |
| [Notifications](services/notifications) | 18087 | Local email records |

Catalog and inventory share one transaction so price and stock agree. Orders keeps the
checkout snapshot and references IDs from other services. Applications never join another
service's tables. One PostgreSQL server keeps the local footprint small and shares a failure domain.

## How checkout recovers

```mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> RESERVED: Basket available
    PENDING --> CANCELLED: Shop or stock unavailable
    RESERVED --> CANCELLED: Hold expired
    RESERVED --> PAYMENT_PENDING: Hold locked
    PAYMENT_PENDING --> REVIEW: Unresolved after 12 attempts
    REVIEW --> PAID: Verified capture
    REVIEW --> RELEASING: Verified decline
    PAYMENT_PENDING --> PAID: Capture confirmed
    PAYMENT_PENDING --> RELEASING: Declined
    PAID --> CONFIRMED: Inventory committed
    RELEASING --> CANCELLED: Inventory released
```

1. **Accept once.** Orders stores a client UUID, request hash and workflow. The first receipt
   committed for the key wins concurrent races. A changed request returns 409.
2. **Reserve atomically.** Catalog groups repeated lines, locks products in ID order, checks
   every balance and batches the updates. An unclaimed hold expires after five minutes.
   Locking the hold before the payment call prevents expiry while funds are uncertain.
3. **Collect payment.** Orders checks the operation ID and issues a capture only when absent.
   Payments stores UNKNOWN before provider I/O. A lost reply triggers a lookup with the original
   reference. Only an authoritative ABSENT permits re-submission with the same key.
4. **Finish or compensate.** A verified decline releases stock. A successful capture commits
   inventory. If confirmation is unavailable, the PAID workflow retries that step. A separate
   refund uses its own UUID and locks the successful capture. All non-declined refunds count
   toward the cap, including unresolved requests. Refunds never automatically restock goods.
5. **Notify after commit.** Orders writes terminal state and one outbox row per destination in
   one transaction. Workers claim due rows with SKIP LOCKED, publish persistent messages with
   mandatory routing and wait for confirms. A crash can cause another delivery. Consumers commit
   their inbox and business changes together before acknowledging. Retries wait 2, 8 and 30
   seconds and then move to the destination's dead-letter queue.

No database transaction spans a remote HTTP request. The saga uses expiring claims and conditional
updates so a late worker cannot overwrite a more recent claim. A broker notification can speed
up recovery. A scheduled lookup also runs when the broker is unavailable.

## When dependencies fail

| Failure | Customer-visible result | Recovery |
|---|---|---|
| Orders or its database unavailable | No dependable receipt | Retry with the original UUID |
| Merchants or Catalog unreachable | Pending | Resume the saved step after backoff |
| Stock unavailable | Cancelled | No charge submitted |
| Payments or provider times out | Pending, then review if unresolved | Retain stock and reconcile the original reference |
| Confirmed decline | Cancelled once stock returns | Retry release idempotently |
| RabbitMQ offline | Checkout can complete | Unsent events accumulate and drain on recovery |
| Shipping, ERP or Notifications offline | Downstream records appear later | Durable queues retain work, inspect dead letters for failed handlers |

Check `GET /actuator/health`, authenticated `GET /api/v1/monitor` on each port and
`GET /api/v1/sagas` on Orders. Use `docker compose logs -f orders payments` to follow an
operation UUID. Each dependency has an independent Resilience4j circuit. A single half-open probe checks
recovery. [Orders policies](services/orders/src/main/resources/application.yml) configure
Merchants (75% of 4), Catalog (100% of 3) and Payments (50% of 6, minimum 4 calls).
The [provider](services/payments/src/main/resources/application.yml) uses 75% of 4 with a
minimum of 3 calls. [RabbitMQ](libraries/runtime/src/main/resources/runtime.properties) uses
three consecutive failures. Catalog waits three seconds before probing, the others five.
Database access failures do not count as broker failures. Inspect Micrometer state at
`GET /actuator/metrics/resilience4j.circuitbreaker.state` with that service's internal token. Never force a pending payment to success.
The [runbook](docs/migration.md) covers manual reconciliation and demo limits.

## Verification

Run `./gradlew test bootJar` (Windows `.\gradlew.bat test bootJar`) with JDK 26.
CI runs the additional PostgreSQL ledger suite, synthetic data import, Docker failure demo and
CodeQL. The [build](build.gradle) produces one executable JAR per service. No query-count or
latency improvements are claimed without benchmarks.
