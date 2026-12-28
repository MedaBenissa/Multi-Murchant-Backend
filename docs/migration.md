# Migration and review guide

## Scope and fallback

The seven-service demo deliberately has a new HTTP contract. The previous frontend requires
an adapter or changes to its endpoints and authentication. The old application is preserved at
[29a78c7](https://github.com/Multi-Merchant-Platform/Multi-Murchant-Backend/commit/29a78c776942d23d5220f1324e6d3e00a2d7f46e).
[635beaf](https://github.com/Multi-Merchant-Platform/Multi-Murchant-Backend/commit/635beaf37dd8467329f3eadcf2ec353ada1afc8e)
has the same application source with the database dump removed from the working tree.
Use a separate checkout for comparisons. Never load an earlier database volume into this stack.

The previous Clerk login, merchant role policies, storefront designer, subscriptions, image and
digital delivery, manual bank proofs, hosted payment links, live Darb and ERPNext clients stay
in that revision. The new demo exercises a physical order, capture, refund and downstream
processing. It does not route live transactions. The demo token grants access across shops.
Services use HTTP over the Compose network with per-destination credentials and a shared local
broker account. A public deployment needs real user and tenant authorization, TLS, broker ACLs
and managed secrets.

## Offline data rehearsal

Fresh demo volumes apply Flyway seeds automatically. Skip this section for normal use.
For an offline rehearsal, use a sanitized snapshot at the original schema version and fresh,
empty owner databases. Disable the two Compose SPRING_FLYWAY_LOCATIONS overrides so Flyway
runs only db/shared and db/migration. Run migrations, stop application writers and take backups.
Use Python with psycopg 3.2.9. Provide OFFLINE_SOURCE and OFFLINE_TARGET through protected
libpq connection settings. The source must be read-only. Point the target at just one owner.

Run `python infrastructure/migrate.py merchants`, then repeat with the matching target for
catalog, orders, payments, shipping, erp and notifications. The import reads an explicit
projection under repeatable read, copies in bulk, checks row counts, advances active sequences
and refuses nonempty tables. Each destination commits separately. Rehearse on isolated copies,
retain the frozen source snapshot and verify totals by merchant and currency before any cutover.
If an import fails, restore the affected target snapshot and correct the data before retrying.

| Owner | Source | Destination and limits |
|---|---|---|
| Merchants | merchants | Shop IDs, slug, display name, currency and active flag |
| Catalog | products, product_colors | Only active physical SKUs without color variants. Compare counts and stock separately. |
| Orders | orders | legacy_orders with original status and amounts |
| Payments | ezone_pay_payments | legacy_payments without provider credentials or links |
| Shipping | darb_assabil_shipments | legacy_shipments |
| ERP | erpnext_order_mappings | legacy_mappings |
| Notifications | merchant_notifications | legacy_notifications without customer data |

History is separate from active workflows and cannot trigger captures, credits, dispatch or
emails. Unsupported data stays in the source archive. Resolve open financial commitments
individually before switching writers. Reverting code cannot undo money movement.

## Recovery

- Use the original UUID to query an operation. Pending sagas resume from their last committed
  step. A lost lease becomes reclaimable after 25 seconds. During provider downtime, payment
  lookups back off with jitter. Only the simulator promises a durable authoritative ABSENT.
- Investigate REVIEW by matching the original merchant, UUID, amount and currency against
  the provider record. After restoring provider access, request another lookup with
  `PUT /internal/v1/operations/{merchant}/{key}/reconcile` using the Payments inbound credential.
  A review request cannot invent a success, release inventory or authorize a refund.
- A dead-letter count of -1 means no reading yet. A broker outage can leave the last count
  stale. For a poison message, inspect the event type and correlation ID, fix the consumer
  or malformed producer, then republish to the original queue with the same IDs and a fresh
  retry count. Confirm publication before removing the dead letter.
- The demo simulates local side effects in PostgreSQL. Real downstream endpoints need their
  own deduplication keys. Inbox delivery by itself cannot make an external SMTP call atomic.

## What to review

1. **Orders** — Why does a stored 202 stay unchanged after GET shows CONFIRMED?
2. **Catalog** — How does locking the products in sorted order help with overlapping baskets?
3. **Payments** — Why does UNKNOWN consume refundable balance? What if a response was lost?
4. **Merchants** — Which storefront data must checkout know before quoting money?
5. **Shipping** — Why should repeated deliveries lead to one tracking number?
6. **ERP** — What happens if a credit arrives before its invoice?
7. **Notifications** — When may a worker acknowledge a message? How does it handle a lost confirm?

Run the [failure demo](../tests/demo.py) and follow one correlation ID through logs and the
per-service monitors. The [import rehearsal](../tests/import_check.py) exercises a synthetic
source schema inside CI. It checks column mapping and duplicate import protection, not every
legacy record or provider-specific edge case.
