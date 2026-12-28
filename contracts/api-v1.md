# HTTP and messages v1

The demo binds only to 127.0.0.1. Send JSON, an operator bearer token and optional
`X-Correlation-Id` to /api/v1. The operator represents a trusted local platform administrator
with access to all test stores. Health probes at /actuator/health need no token.

| Port | Method and path | Request or result |
|---|---|---|
| 18082 | GET /api/v1/merchants | Up to 100 stores |
| 18082 | GET /api/v1/merchants/{id} | Store by numeric ID |
| 18082 | POST /api/v1/merchants | `{"slug":"echo","name":"Echo","currency":"EUR"}` returns 201 or duplicate slug 409 |
| 18083 | GET /api/v1/merchants/{id}/products | Up to 100 products including available stock |
| 18083 | POST /api/v1/merchants/{id}/products | `{"name":"Cable","stock":7,"price":5.50}` returns 201 |
| 18081 | POST /api/v1/orders | `{"merchantId":1,"items":[{"productId":1,"quantity":1}]}` |
| 18081 | POST /api/v1/orders/{id}/refunds | `{"amount":3.50}` for a confirmed order, fresh UUID |
| 18081 | GET /api/v1/operations/{uuid} | Current operation state, amount, attempt count and timestamps |
| 18081 | GET /api/v1/sagas | Outstanding work and dependency circuits |
| 18085 | GET /api/v1/shipments | Query merchantId and orderId |
| 18085 | PUT /api/v1/shipments/{merchant}/{order}/dispatch | Idempotently set DISPATCHED |
| 18086 | GET /api/v1/entries | Query merchantId and orderId for invoices and credits |
| 18087 | GET /api/v1/emails | Query merchantId and orderId for local deliveries |
| All seven | GET /api/v1/monitor | Publisher circuit, dead-letter count and age of unsent work |

## Storefront checkout

The React build uses the same origin on port 8080. Nginx strips `/gateway` and forwards
only the public storefront routes to Orders. No operator credentials go to the storefront.

| Method and path after the proxy | Contract |
|---|---|
| GET /api/public/storefronts/{slug} | Active merchant, default published theme and up to 100 physical products |
| POST /api/public/storefronts/{slug}/orders | Basket and delivery details below. Requires two independent client-generated UUIDs. |
| GET /api/public/storefronts/{slug}/orders/{uuid} | Current order ID, state, amount and currency, plus a Stripe `checkoutUrl` when available. Requires the original private token. |

Send the operation UUID in `Idempotency-Key` and a separate random UUID v4 in
`X-Checkout-Token`. Save both before the first POST. Retries reuse both and the same body.
A different token cannot read the order. The server stores its hash. Never put the token
in URLs, logs or broker payloads. Treat the Checkout URL as private.

```json
{
  "items": [{"productId": 2, "quantity": 1}],
  "delivery": {
    "name": "Test Buyer",
    "phone": "+12025550123",
    "city": "Example",
    "area": "West",
    "address": "Test address"
  }
}
```

All delivery fields are required, up to 100 characters each. Use fictional data in the demo.
Orders derives the merchant from the URL and obtains prices from Catalog. A confirmed
order event may contain `data.items` with product ID, name, unit price and quantity.
Events created before this change have no item snapshot and cannot start external exports.
Shipping retrieves the delivery address from Orders through authenticated
`GET /internal/v1/delivery/{merchant}/{order}` only during an explicit shipment request.

See [provider configuration and export requests](../docs/integrations.md).

## Order and refund writes

Use a canonical lowercase UUID in `Idempotency-Key`. A logical operation retains its key through
retries. Changes to merchant, ordered basket lines, original order or refund amount conflict
with an existing key. One order has 1–50 lines, with at most 1,000 units per product across
all lines. Prices come from Catalog. Use positive amounts with at most two decimal places.

A successful checkout or refund returns 201, in-progress work returns 202 and a terminal
rejection returns 409. A receipt contains `id`, `operationId` (the UUID) and `state`.
An identical retry returns the saved initial status and receipt. Poll the operation URL to see
a later outcome. Invalid UUIDs or invalid bodies return 400, key conflicts return 409 and
unauthorized requests return 401. A refund has its own numeric ID and points to the original
order. REFUNDED means that specific amount was returned. It never automatically restocks goods.

## Service authentication and calls

/internal/v1 uses the destination's separate bearer credential. Orders calls Merchants
`GET /internal/v1/merchants/{id}` for active status and currency. It calls Catalog
`PUT /internal/v1/reservations/{uuid}` with the checkout basket, then empty PUT requests
with suffixes /lock, /confirm or /release. Each reply includes state and total.
A new request can only lock a HELD reservation before its deadline.

Payments listens on 18084. Orders looks up `GET /internal/v1/operations/{merchant}/{uuid}`
and submits `POST /internal/v1/operations` with the [command](payment-v1.schema.json)
and matching UUID header when absent. A 202 here means the operation is durable.
Authenticated operators can inspect `GET /internal/v1/monitor` and resume a REVIEW with
`PUT /internal/v1/operations/{merchant}/{uuid}/reconcile` using the payment service credential.
This triggers a lookup and cannot force a financial outcome.

## RabbitMQ

The default exchange routes persistent messages to one durable queue per target.
The message ID equals the event ID. The correlation ID is the original operation UUID.
Each receiving database has a unique inbox entry per event. Order is not guaranteed.

| Contract | Producer | Destination queues |
|---|---|---|
| [payment.outcome.v1](payment-v1.schema.json) | Payments | orders.v1 |
| [order.confirmed.v1](order-v1.schema.json) | Orders | shipping.v1, erp.v1, notifications.v1 |
| order.cancelled.v1, refund.declined.v1 | Orders | notifications.v1 |
| refund.succeeded.v1 | Orders | erp.v1, notifications.v1 |

Retry queues have suffixes .retry.2, .retry.8 and .retry.30. After three retries inspect
the destination's .dead queue. Correct the cause and replay with the same event ID.
