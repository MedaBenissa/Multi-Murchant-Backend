# Multi Merchant Backend

A Spring Boot commerce platform for independent merchants. It serves public storefronts, protects merchant operations with Clerk and membership checks, and coordinates orders, payments, digital delivery, subscriptions, shipping and ERPNext synchronization.

[Frontend](https://github.com/MedaBenissa/Multi-Merchant-Frontend) · [ERPNext OAuth setup](docs/erpnext-oauth-setup.md) · [Sync lifecycle](docs/erpnext-sync-lifecycle.md)

## Phase 2 · Payments review

### Online checkout today

The **Checkout and Orders API** is the part of the Spring Boot monolith that handles storefront
orders. It checks and reserves stock before returning **201 Created** with payment pending.
Inventory still lives in the same transaction. The standalone **Payments Service** processes
the charge separately. The storefront can poll the API for the result.

```mermaid
flowchart TD
    Store["Storefront"] -->|"HTTP · Place order or check status"| API
    subgraph Orders["Order processing · monolith"]
        API["Checkout and Orders API"] -->|"Order, stock and request in one commit"| ODB[("Orders and stock · PostgreSQL")]
        ODB -->|"Read request outbox"| OW["Order Messaging Worker"]
        OW -->|"HTTP · Apply payment outcome"| API
    end
    OW -->|"Publish payment.request.v1"| Q["RabbitMQ"]
    Q -->|"Deliver payment.outcome.v1"| OW
    Q -->|"Deliver payment.request.v1"| PW
    PW -->|"Publish payment.outcome.v1"| Q
    subgraph Payments["Payment processing"]
        PW["Payment Messaging Worker"] -->|"HTTP · Submit operation"| Pay["Payments Service"]
        Pay -->|"Result and outcome in one commit"| PDB[("Payment ledger · PostgreSQL")]
        PDB -->|"Read outcome outbox"| PW
    end
    style Orders fill:none,stroke:none
    style Payments fill:none,stroke:none
```

Each worker reads its own database's **outbox** of unsent messages. It marks a message sent
only after RabbitMQ confirms publication. That confirmation means the broker accepted the
message. Only a successful payment outcome lets the API mark the order paid.

On the way back, the API records the outcome's event ID in its **inbox** and updates the order
in one transaction. If a worker crashes before acknowledging delivery, a replay is safe.

### Why checkout can return before payment

| Decision | When it happens | What the shopper sees |
|---|---|---|
| Can we reserve the items? | Synchronous stock check under lock during checkout | Out of stock, or a created order with payment pending |
| Can we collect payment? | Asynchronous request through RabbitMQ. Payments waits for the provider's HTTP response on its own worker. | Pending while processing, then paid on success or cancelled on a confirmed decline |
| Did a timed-out charge succeed? | Payments looks up the original operation before considering another attempt | Stock stays held while pending or awaiting review |

If RabbitMQ is offline, the committed request stays in the order outbox. If the browser loses
the checkout response, retry with the same UUID to recover the original receipt.
See [delivery and recovery](services/payment-service/README.md#delivery-and-recovery) for the two acknowledgements and retry limits.

### Local demo

```sh
docker compose up --build
```

Only the API listens on the host. Local demos and tests use synthetic data and a payment
simulator. No provider account is needed. From another terminal, run `python3 tests/payments_demo.py`
(Windows uses `python`). The demo temporarily stops RabbitMQ, submits a duplicate checkout,
restarts the API, verifies event delivery and exercises payment failure and recovery.

[Payment boundaries and failure handling](services/payment-service/README.md) ·
[Event contract](contracts/payment-v1.schema.json) ·
[Reproducible demo](tests/payments_demo.py) ·
[Original source revision](https://github.com/Multi-Merchant-Platform/Multi-Murchant-Backend/commit/29a78c776942d23d5220f1324e6d3e00a2d7f46e)

The original combined deployment remains available. Compose enables the new online payment
path. Bank proof review, cash, merchant provider administration and historical hosted-link
webhooks still use the original modules. The other six service extractions are pending.

## Legacy deployment architecture

Four Gradle modules produce independently runnable Spring Boot applications. Only the API accepts HTTP requests. The workers poll shared PostgreSQL tables, so an unavailable provider does not have to run inside the API process.

| Module | Responsibility | Release artifact |
| --- | --- | --- |
| `services/api` | Merchant and storefront endpoints, checkout, webhooks, database migrations | `multi-merchant-api.jar` |
| `services/orders` | Find overdue bank transfers, lock and recheck each order before cancellation | `multi-merchant-orders.jar` |
| `services/billing` | Retry payment webhooks, reconcile payments and expire subscriptions | `multi-merchant-billing.jar` |
| `services/erp` | Claim queued order mappings and synchronize them with ERPNext | `multi-merchant-erp.jar` |

The root project supplies the domain model, transactions, persistence and provider clients to each executable. Checkout, inventory and synchronous payment operations still share transaction boundaries. The services share a schema and should be upgraded together. Run one instance of each worker until duplicate execution across replicas has been tested.

## Get started

Use JDK 26, the included Gradle wrapper and a fresh PostgreSQL 18 database. Run these commands from the repository root. In PowerShell, use `Copy-Item` for `cp` and `.\gradlew.bat` for `./gradlew`.

```sh
cp .env.example .env
./gradlew test
./gradlew bootJar
```

The tests use H2 and test-only provider configuration. To start the application, edit the untracked `.env` file before launching. Spring imports it from the current working directory.

| Setting | Local configuration |
| --- | --- |
| Database | Set `SPRING_DATASOURCE_URL` to a JDBC URL such as `jdbc:postgresql://localhost:5432/commerce`, plus `SPRING_DATASOURCE_USERNAME` and `SPRING_DATASOURCE_PASSWORD`. |
| Schema | The template enables `SPRING_PROFILES_ACTIVE=production`. On an empty database this runs Flyway and validates the schema. Back up an existing database and check its Flyway history before upgrading. |
| Identity | Configure `CLERK_ISSUER` and `CLERK_JWK_SET_URI` for the same Clerk application as the frontend. Set `CORS_ALLOWED_ORIGINS=http://localhost:5173` for Vite. |
| Storage | Set the Cloudflare R2 endpoint, key ID, secret, public bucket and public base URL in all processes. Use a separate private bucket for payment proofs. |
| Integrations | Set the matching master keys and provider credentials for features you enable. For email use `RESEND_API_KEY` and `RESEND_FROM_ADDRESS` with `CUSTOMER_DELIVERY_EMAIL_ENABLED=true`. |

Never commit `.env` or copy live credentials into test fixtures.

### Run locally as one process

```sh
./gradlew :bootRun
```

The root task includes all three workers. The existing Dockerfile also builds this combined application. The API defaults to port 8080. With the production profile, check `http://localhost:8080/actuator/health`. Without it the management port defaults to 8081. Set a management bind address only when using a separate port.

### Run as separate services

Start the API first and wait for a healthy response so Flyway can finish. Launch the other commands in separate terminals with the same database and provider settings. Workers start without HTTP listeners and disable schema changes.

```sh
java -jar services/api/build/libs/multi-merchant-api.jar
java -jar services/orders/build/libs/multi-merchant-orders.jar
java -jar services/billing/build/libs/multi-merchant-billing.jar
java -jar services/erp/build/libs/multi-merchant-erp.jar
```

Stop the combined process before starting the separate services to avoid running jobs twice. Budget database connections across all four processes using `DB_MAX_POOL_SIZE` and `DB_MIN_IDLE`.

## Tests and delivery

Pull requests to `main` and pushes to `main` run JUnit tests, build the JARs, and run a PostgreSQL smoke test. The tests cover merchant isolation, payment expiry, rate limits, webhook retries, ERPNext and shipping. The smoke test boots all four JARs together, checks health and verifies that the merchant endpoint rejects an unauthenticated request. External provider calls are outside the smoke test.

To repeat the smoke test, use Python 3 and a **disposable local database**. Export `SPRING_DATASOURCE_URL` beginning with `jdbc:postgresql://127.0.0.1:`, username and password in your shell. Run `python3 .github/scripts/smoke.py` after building. The test applies migrations and uses port 18080.

The public repository also runs CodeQL. Push a reviewed version tag such as `v1.0.0` to publish the four tested JARs and `SHA256SUMS` to GitHub Releases. Verify downloaded artifacts with `sha256sum --check SHA256SUMS`. Deploy the API before the workers. Roll back to a matched set of JARs only after checking schema compatibility. The workflow does not modify live infrastructure.
