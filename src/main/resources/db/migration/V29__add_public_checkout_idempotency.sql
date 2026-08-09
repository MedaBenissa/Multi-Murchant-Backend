ALTER TABLE orders
    ADD COLUMN IF NOT EXISTS checkout_idempotency_key VARCHAR(80),
    ADD COLUMN IF NOT EXISTS checkout_request_fingerprint VARCHAR(64);

CREATE UNIQUE INDEX IF NOT EXISTS uk_orders_merchant_checkout_idempotency_key
    ON orders (merchant_id, checkout_idempotency_key)
    WHERE checkout_idempotency_key IS NOT NULL;
