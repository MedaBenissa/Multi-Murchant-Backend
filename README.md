# Multi-Merchant Platform

A checkout system for independent online shops. Each shop has its own catalog and stock.
Customers can browse a React storefront, place an order and return from Stripe Checkout to
check its status. Seven Java 26 and Spring Boot 4.1 services coordinate the work through
HTTP, PostgreSQL and RabbitMQ.

The project focuses on three failure cases. Two buyers want the last item, a payment
succeeds but its response gets lost, or RabbitMQ stops during checkout. Each case has a
repeatable test.

[Storefront source](https://github.com/MedaBenissa/Multi-Merchant-Frontend/tree/407f0b1233fa26912903de86e2c048b4af9d475c) · [API and events](contracts/api-v1.md) · [Provider setup](docs/integrations.md) · [Migration guide](docs/migration.md)

## Run the shop locally

With Docker Compose v2 and Linux containers, run this from the repository root.

```sh
docker compose up --build
```

The first build downloads a pinned revision of the React frontend, Java and Node dependencies
and container images. Compose generates local credentials, creates the databases and seeds
two shops on fresh volumes. No provider account is required.

1. Open [Demo shop](http://localhost:8080/store/demo/products) or [Second shop](http://localhost:8080/store/second/products).
2. Pick a product, add it to the cart and check out with fictional delivery details.
3. The default simulator completes the payment locally. In Stripe test mode, follow the
   hosted checkout link and return to the same tab. The shop checks the saved order.
4. Stop with `docker compose down`. Named volumes retain orders, credentials and stock.

### What is connected

| Component | Default demo | Optional connection |
|---|---|---|
| Storefront | React product pages, cart and physical checkout | Stripe-hosted card entry in test mode |
| Payments | Deterministic simulator for outages, declines and lost replies | Stripe Checkout Sessions and partial refunds |
| ERP | Local invoice and credit records | Export a confirmed order as an ERPNext draft Sales Order |
| Shipping | Local shipment and dispatch records | Create a Darb Assabil contact and shipment, then query tracking |
| Notifications | Local mailbox | No external email delivery |

[Configure Stripe, ERPNext and Darb Assabil](docs/integrations.md). Partner exports require
an explicit, authenticated request. A simulated order cannot trigger an external shipment
by itself. The delivery fee is separate from the product total.

This is a local portfolio demo. It uses a default storefront layout and supports simple
physical products. The original Clerk dashboard, custom themes, variants, digital delivery,
subscriptions and EzonePay screens use the [earlier application](docs/migration.md).
The operator token grants access across shops. Keep the stack on localhost and use test data.

## Architecture

Solid arrows are HTTP calls. Dashed arrows are asynchronous deliveries through RabbitMQ.
The storefront proxy exposes only public shop routes. Each service owns a separate database
and login on one PostgreSQL server. That keeps local setup small but shares a failure domain.

```mermaid
flowchart TD
    Shop["React storefront"] -->|"Browse and check out"| Orders["Orders"]
    Orders -->|"Resolve shop"| Merchant["Merchants"]
    Orders -->|"Price and reserve basket"| Catalog["Catalog and Inventory"]
    Orders -->|"Capture, look up or refund"| Payments["Payments"]
    Payments -->|"Test mode"| Stripe["Stripe Checkout"]
    Shop -->|"Hosted card entry"| Stripe
    Payments -.->|"Payment outcome"| Broker["RabbitMQ"]
    Broker -.->|"Resume checkout"| Orders
    Orders -.->|"Order and refund events"| Broker
    Broker -.-> Shipping["Shipping"]
    Broker -.-> ERP["ERP"]
    Broker -.-> Notify["Notifications"]
    Shipping -->|"Requested shipment"| Darb["Darb Assabil"]
    ERP -->|"Requested draft"| Next["ERPNext"]
```

| Service | Local port | Owns |
|---|---:|---|
| [Orders](services/orders) | 18081 | Public checkout, delivery details, receipts and recovery |
| [Merchants](services/merchants) | 18082 | Shop identity, availability and currency |
| [Catalog and Inventory](services/catalog) | 18083 | Prices, stock, item snapshots and reservations |
| [Payments](services/payments) | 18084 | Financial operations, provider references and reconciliation |
| [Shipping](services/shipping) | 18085 | Shipments and carrier references |
| [ERP](services/erp) | 18086 | Invoices, credits and ERPNext document references |
| [Notifications](services/notifications) | 18087 | Local email records |

## How checkout recovers

```mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> RESERVED: Basket available
    PENDING --> CANCELLED: Shop or stock unavailable
    RESERVED --> CANCELLED: Hold expired
    RESERVED --> PAYMENT_PENDING: Hold locked
    PAYMENT_PENDING --> REVIEW: Unresolved payment
    REVIEW --> PAID: Verified capture
    REVIEW --> RELEASING: Verified decline
    PAYMENT_PENDING --> PAID: Capture confirmed
    PAYMENT_PENDING --> RELEASING: Declined or expired unpaid
    PAID --> CONFIRMED: Inventory committed
    RELEASING --> CANCELLED: Inventory released
```

1. **Accept once.** Orders saves the request before calling another service. A worker
   resumes unfinished steps after a crash. A claim expires after 25 seconds, and a late
   worker cannot overwrite a newer claim.
2. **Reserve stock.** Catalog groups repeated items, locks products in ID order, checks
   every balance and batches the updates. Keeping prices and stock together lets Catalog
   save the exact basket in one transaction. Unclaimed holds expire after five minutes.
3. **Resolve payment.** Orders locks the reservation before requesting payment. Payments
   saves `UNKNOWN` before contacting the provider. A timeout keeps the stock locked while
   Payments checks the original operation. Returning from Stripe does not confirm payment.
4. **Finish or compensate.** A verified decline releases stock. A paid order retries
   inventory confirmation if Catalog is down. Refunds have separate keys. Pending refunds
   count against the captured amount, and a refund does not automatically restock an item.
5. **Notify after commit.** Orders commits the final state and an outbox row per destination
   in one transaction. [Workers](libraries/runtime/src/main/java/com/platform/shared/Delivery.java)
   claim rows with `SKIP LOCKED`, send persistent messages and wait for publisher confirms.
   Consumers commit their inbox entry and business change before acknowledging. Retries wait
   2, 8 and 30 seconds before a failed message goes to the dead-letter queue.

### Stored HTTP responses and safe retries

The client generates one UUID per order or refund. Orders stores the first HTTP status and
JSON receipt alongside that key and a hash of the request. If two identical requests race,
the first saved receipt wins.

Suppose the server saves a `202 Accepted` receipt while payment is pending. The connection
drops, then the payment succeeds.

| Client action | Result |
|---|---|
| Repeat the POST with the original key and body | The same `202` receipt and `PAYMENT_PENDING`, with no new order |
| Read the operation using GET | The current state, now `CONFIRMED` |
| Reuse the key with a different quantity | `409 Conflict` |

The storefront keeps a separate private receipt token for status checks. The
[API contract](contracts/api-v1.md) also documents the operator endpoints.

## Failure scenarios

| Failure | Customer sees | Recovery |
|---|---|---|
| Orders or its database unavailable | No reliable receipt | Retry with the saved key and body |
| Merchants or Catalog down | Store unavailable or accepted order pending | Retry loading or resume the saved step |
| Last item already reserved | Cancelled | No charge submitted |
| Payment response lost | Pending or under review | Reconcile before releasing stock or refunding |
| RabbitMQ offline | Checkout can complete | Outbox workers drain the backlog after recovery |
| Shipping, ERP or Notifications offline | Downstream records appear later | Durable queues retain the work |
| Partner export interrupted | Order stays confirmed | Inspect the export before attempting another write |

Use `GET /actuator/health`, authenticated `GET /api/v1/monitor` and Orders'
`GET /api/v1/sagas`. Follow an operation UUID in `docker compose logs -f orders payments`.
The [shared runtime](libraries/runtime) exposes Resilience4j circuit states through
`/actuator/metrics/resilience4j.circuitbreaker.state` with the internal service token.

## Verify the failure cases

On a disposable simulator stack, run `python tests/demo.py` in another terminal. The
script stops RabbitMQ, submits duplicate orders and restarts Orders. It verifies all
three deliveries after recovery and forces a replay to check for duplicate effects.
It also races refunds, simulates a lost payment response, kills Orders during an
uncertain payment and races two buyers for the final unit.

Run `./gradlew test bootJar` with JDK 26 for the Java suite. [CI](.github/workflows/backend-ci.yml)
also exercises the PostgreSQL ledger, synthetic data import, dead-letter handling,
circuit recovery and [browser checkout](tests/storefront.py). Provider contract tests
use fixtures. They do not access external merchant accounts or measure throughput.
