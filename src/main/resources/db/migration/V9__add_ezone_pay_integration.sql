ALTER TABLE orders
    ADD COLUMN IF NOT EXISTS amount_due_now NUMERIC(19, 2),
    ADD COLUMN IF NOT EXISTS cash_due_on_delivery NUMERIC(19, 2);

UPDATE orders
SET amount_due_now = CASE
        WHEN payment_method = 'BankTransfer' THEN COALESCE(subtotal, 0)
        ELSE 0
    END,
    cash_due_on_delivery = CASE
        WHEN payment_method = 'BankTransfer' THEN COALESCE(shipping_amount, 0)
        ELSE COALESCE(total_amount, 0)
    END
WHERE amount_due_now IS NULL
   OR cash_due_on_delivery IS NULL;

ALTER TABLE orders
    ALTER COLUMN amount_due_now SET DEFAULT 0,
    ALTER COLUMN amount_due_now SET NOT NULL,
    ALTER COLUMN cash_due_on_delivery SET DEFAULT 0,
    ALTER COLUMN cash_due_on_delivery SET NOT NULL;

DO $$
DECLARE
    constraint_name TEXT;
BEGIN
    FOR constraint_name IN
        SELECT c.conname
        FROM pg_constraint c
        JOIN pg_class t ON t.oid = c.conrelid
        JOIN pg_namespace n ON n.oid = t.relnamespace
        WHERE t.relname = 'orders'
          AND n.nspname = current_schema()
          AND c.contype = 'c'
          AND pg_get_constraintdef(c.oid) ILIKE '%payment_method%'
    LOOP
        EXECUTE format('ALTER TABLE orders DROP CONSTRAINT IF EXISTS %I', constraint_name);
    END LOOP;
END $$;

ALTER TABLE orders
    ADD CONSTRAINT orders_payment_method_check
        CHECK (payment_method IN ('Cash', 'BankTransfer', 'EzonePay'));

ALTER TABLE orders
    ADD CONSTRAINT orders_payment_split_non_negative_check
        CHECK (amount_due_now >= 0 AND cash_due_on_delivery >= 0);

CREATE TABLE ezone_pay_connections (
    id BIGSERIAL PRIMARY KEY,
    merchant_id BIGINT NOT NULL UNIQUE,
    base_url VARCHAR(2048) NOT NULL,
    encrypted_api_key TEXT NOT NULL,
    api_key_prefix VARCHAR(40) NOT NULL,
    status VARCHAR(50) NOT NULL,
    payment_methods_json TEXT NOT NULL DEFAULT '[]',
    excluded_payment_method_ids_json TEXT NOT NULL DEFAULT '[]',
    webhook_subscription_id VARCHAR(100),
    webhook_callback_url VARCHAR(2048),
    encrypted_webhook_secret TEXT,
    webhook_callback_token VARCHAR(80) NOT NULL UNIQUE,
    webhook_active BOOLEAN NOT NULL DEFAULT FALSE,
    last_verified_at TIMESTAMPTZ,
    last_reconciled_at TIMESTAMPTZ,
    last_error_code VARCHAR(100),
    last_error_message VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_ezone_pay_connection_merchant
        FOREIGN KEY (merchant_id) REFERENCES merchants(id) ON DELETE CASCADE,
    CONSTRAINT ck_ezone_pay_connection_https
        CHECK (base_url LIKE 'https://%')
);

CREATE TABLE ezone_pay_payments (
    id BIGSERIAL PRIMARY KEY,
    merchant_id BIGINT NOT NULL,
    connection_id BIGINT NOT NULL,
    order_id BIGINT NOT NULL UNIQUE,
    payment_link_id VARCHAR(100) UNIQUE,
    payment_link_url VARCHAR(2048),
    order_reference VARCHAR(160) NOT NULL UNIQUE,
    internal_reference VARCHAR(160) NOT NULL,
    amount NUMERIC(19, 2) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    status VARCHAR(50) NOT NULL,
    public_status_token_hash CHAR(64) NOT NULL UNIQUE,
    remote_transaction_id BIGINT UNIQUE,
    remote_payment_method VARCHAR(120),
    commission NUMERIC(19, 2),
    expires_at TIMESTAMPTZ NOT NULL,
    paid_at TIMESTAMPTZ,
    last_checked_at TIMESTAMPTZ,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    last_error_code VARCHAR(100),
    last_error_message VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_ezone_pay_payment_merchant
        FOREIGN KEY (merchant_id) REFERENCES merchants(id) ON DELETE CASCADE,
    CONSTRAINT fk_ezone_pay_payment_connection
        FOREIGN KEY (connection_id) REFERENCES ezone_pay_connections(id) ON DELETE CASCADE,
    CONSTRAINT fk_ezone_pay_payment_order
        FOREIGN KEY (order_id) REFERENCES orders(id) ON DELETE CASCADE,
    CONSTRAINT ck_ezone_pay_payment_amount
        CHECK (amount > 0)
);

CREATE INDEX idx_ezone_pay_payment_reconciliation
    ON ezone_pay_payments (status, expires_at, created_at);

CREATE TABLE ezone_pay_webhook_events (
    id BIGSERIAL PRIMARY KEY,
    connection_id BIGINT NOT NULL,
    merchant_id BIGINT NOT NULL,
    event_type INTEGER NOT NULL,
    transaction_id BIGINT NOT NULL,
    order_reference VARCHAR(160),
    payload_sha256 CHAR(64) NOT NULL,
    raw_payload TEXT NOT NULL,
    status VARCHAR(40) NOT NULL,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL,
    last_error_code VARCHAR(100),
    last_error_message VARCHAR(500),
    received_at TIMESTAMPTZ NOT NULL,
    processed_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_ezone_webhook_event
        UNIQUE (connection_id, event_type, transaction_id),
    CONSTRAINT fk_ezone_webhook_connection
        FOREIGN KEY (connection_id) REFERENCES ezone_pay_connections(id) ON DELETE CASCADE,
    CONSTRAINT fk_ezone_webhook_merchant
        FOREIGN KEY (merchant_id) REFERENCES merchants(id) ON DELETE CASCADE
);

CREATE INDEX idx_ezone_webhook_retry
    ON ezone_pay_webhook_events (status, next_attempt_at, received_at);
