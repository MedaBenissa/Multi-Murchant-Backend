# External integrations

The default stack requires no external accounts. Use a disposable project and fictional
data for each integration. Keep secrets in a local, ignored `.env` file or inject them
from the environment. Never put them into a frontend build, Git, screenshots or logs.
Compose passes settings to the relevant service. Anyone with Docker administrative
access can inspect container environments.

## Stripe test checkout

1. Obtain a secret key from a [Stripe sandbox](https://docs.stripe.com/testing).
   Set `PAYMENTS_MODE=stripe` and `STRIPE_SECRET` to that account's test key.
   The service rejects live keys. Keep the same account for the lifetime of the database.
2. Run `docker compose -p merchant-stripe up --build` with the simulator stack stopped.
   New project names keep provider references separate. Do not run the outage script here.
3. Open [the shop](http://localhost:8080/store/demo/products) in a browser. Use
   **localhost** throughout. The tab stores a private receipt token and the pending basket.
   Use fictional delivery details with a phone number in international format.
4. Choose **Continue to Stripe test checkout** and use a
   [Stripe test card](https://docs.stripe.com/testing#cards) on the hosted page.
   Return in the same tab. The browser asks Orders for status until confirmation or cancellation.
   A cancelled browser redirect leaves an open session available to resume.
5. For a refund, send the [authenticated refund request](../contracts/api-v1.md) to Orders
   with a new UUID. Payments sends the original PaymentIntent ID and the amount in minor units.
   Compare the result with the sandbox dashboard.

This demo uses one Stripe account and supports EUR, GBP and USD. It charges the basket
total only. It does not split payouts or collect a shipping fee. The service creates a
[Checkout Session](https://docs.stripe.com/api/checkout/sessions/create) with a one-hour
expiry. Card details stay on Stripe's page. The default return origin is
`http://localhost:8080`. Set `STORE_ORIGIN` to an HTTPS origin without a trailing slash
for an isolated staging host.

Payments polls Stripe directly. No webhook endpoint or public tunnel is required. Only a
completed, paid test session with matching merchant, operation, amount, currency and
PaymentIntent can confirm the purchase. An expired unpaid session releases the hold.
When Stripe returns a pending [refund](https://docs.stripe.com/api/refunds/create), the
amount stays reserved until the outcome is known.

After losing a POST response Payments looks for the original object by ID or operation
metadata. It only repeats a POST with the original [idempotency key](https://docs.stripe.com/api/idempotent_requests)
inside the retry window. An ambiguous listing, conflicting details or an expired window
requires review. An operator can [request another lookup](migration.md#recovery).
Never create a second payment to resolve uncertainty.

## Partner exports

The ERP and Shipping consumers save a local snapshot with the inbox transaction. An operator
must request each external write separately. Enable one shop per adapter via its numeric
merchant ID. An unset or different ID returns 404. Use an isolated ERPNext site and a
Darb account approved for testing. **These commands can create actual provider records**
even when checkout used simulated money. Do not run them against a production account.

For the endpoints below, use the service's own inbound credential as a bearer token.
In the local container it is mounted at `/keys/inbound`. Do not send the shared demo
operator token or expose internal routes through the storefront proxy. Use JSON bodies.
Replace `{merchant}` and `{order}` with the IDs of a confirmed storefront order.
Restart Compose after changing configuration.

### ERPNext

Set `ERPNEXT_MERCHANT`, `ERPNEXT_ORIGIN` (HTTPS site origin, no trailing slash) and
`ERPNEXT_TOKEN` (the [Frappe API key and secret](https://docs.frappe.io/framework/user/en/api/rest)
joined by a colon). Grant the service account read and create permissions for Sales Orders
and access to the matching company, warehouse, customer and items.

Use port 18086 and path `/internal/v1/erpnext/{merchant}/orders/{order}`.
GET reads the export state. POST creates one draft Sales Order. Example for product ID 2:

```json
{
  "customer": "Test Customer",
  "company": "Demo Company",
  "warehouse": "Stores - DC",
  "itemCodes": {"2": "CABLE"}
}
```

Replace every example value with an existing ERPNext record. Map every product ID in the
order. Quantities and unit prices come from the reservation. The external purchase order
reference is the operation UUID. The draft uses today in UTC and a proposed delivery date
seven days later. Verify taxes, currency and totals before submitting it in ERPNext.
No automatic invoice submission, remote credits, OAuth connection UI or catalog sync runs.

### Darb Assabil

Set `DARB_MERCHANT`, `DARB_KEY` and `DARB_ACCOUNT`. The client uses the original
Darb API origin `https://v2.sabil.ly` and version `1.0.0`. Use `DARB_ORIGIN` and
`DARB_VERSION` for a provider-approved testing environment. No sandbox URL is assumed.

Use port 18085 and path `/internal/v1/darb/{merchant}/orders/{order}`.
GET reads local status. POST creates a contact and one shipment using the original delivery
details. Provide the carrier service ID, destination country and dimensions per item in cm.

```json
{"service":"your-service-id","countryCode":"LBY","widthCM":12,"heightCM":4,"lengthCM":15}
```

This flow assumes uniform dimensions, prepaid products and delivery payable by the receiver.
Check service availability, destination names, currency and dimensions with the carrier
first. Product prices are never collected a second time. GET the same path with
`/tracking` appended to look up the remote shipment status and reference.

### Interrupted exports

| State | Meaning and action |
|---|---|
| READY | The local snapshot exists and no external write has started. |
| REVIEW | A write is in progress or its result is uncertain. Check the partner before acting. |
| EXPORTED | The remote ID is recorded. Repeating the request returns that ID. |

ERPNext checks the purchase order reference, company and customer before creating a draft.
An identical request can recover a matching document after a lost response. If no match
exists during review, automatic creation stays blocked. Darb does not have a verified
idempotency contract in this project. Check contacts and shipments in the carrier portal
using the order reference. Reconcile ambiguous records manually. The adapter will not
blindly repeat either POST.
