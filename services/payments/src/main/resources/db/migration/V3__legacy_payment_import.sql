-- Offline transfer targets. All merchant, order, reviewer and subscription references
-- are external IDs. No database link or shared runtime credential is needed.
CREATE TABLE IF NOT EXISTS merchant_payment_settings (
    merchant_id BIGINT PRIMARY KEY,
    cash_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    bank_transfer_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    bank_name VARCHAR(120),
    account_holder_name VARCHAR(160),
    account_number VARCHAR(80),
    iban VARCHAR(80),
    transfer_instructions VARCHAR(1000),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS order_payment_proofs (
    id BIGSERIAL PRIMARY KEY,
    merchant_id BIGINT NOT NULL,
    order_id BIGINT NOT NULL,
    original_file_name VARCHAR(255) NOT NULL,
    content_type VARCHAR(40) NOT NULL,
    file_size BIGINT NOT NULL,
    sha256 VARCHAR(64) NOT NULL,
    image_data BYTEA NOT NULL,
    uploaded_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reviewed_at TIMESTAMPTZ,
    reviewed_by_user_id BIGINT,
    CONSTRAINT uk_order_payment_proof_order UNIQUE (order_id),
    CONSTRAINT chk_order_payment_proof_size
        CHECK (file_size > 0 AND file_size <= 5242880),
    CONSTRAINT chk_order_payment_proof_type
        CHECK (content_type IN ('image/jpeg', 'image/png'))
);

CREATE INDEX IF NOT EXISTS idx_order_payment_proofs_merchant_uploaded
    ON order_payment_proofs (merchant_id, uploaded_at DESC);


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
    CONSTRAINT fk_ezone_pay_payment_connection
        FOREIGN KEY (connection_id) REFERENCES ezone_pay_connections(id) ON DELETE CASCADE,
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
        FOREIGN KEY (connection_id) REFERENCES ezone_pay_connections(id) ON DELETE CASCADE
);

CREATE INDEX idx_ezone_webhook_retry
    ON ezone_pay_webhook_events (status, next_attempt_at, received_at);


CREATE TABLE subscription_payments (
    id BIGSERIAL PRIMARY KEY,
    merchant_id BIGINT NOT NULL,
    subscription_id BIGINT NOT NULL,
    plan_code VARCHAR(40) NOT NULL,
    plan_name VARCHAR(100) NOT NULL,
    duration_months INTEGER NOT NULL CHECK (duration_months > 0),
    amount NUMERIC(19, 2) NOT NULL CHECK (amount > 0),
    currency VARCHAR(3) NOT NULL,
    payment_method VARCHAR(30) NOT NULL,
    status VARCHAR(30) NOT NULL,
    reference VARCHAR(80) NOT NULL UNIQUE,
    payment_link_id VARCHAR(100) UNIQUE,
    payment_link_url VARCHAR(2048),
    remote_transaction_id BIGINT UNIQUE,
    proof_object_key VARCHAR(1024),
    proof_file_name VARCHAR(255),
    proof_content_type VARCHAR(40),
    proof_file_size BIGINT,
    proof_sha256 CHAR(64),
    expires_at TIMESTAMPTZ NOT NULL,
    paid_at TIMESTAMPTZ,
    reviewed_at TIMESTAMPTZ,
    reviewed_by_user_id BIGINT,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX idx_subscription_payments_merchant ON subscription_payments (merchant_id, created_at DESC);
CREATE INDEX idx_subscription_payments_review ON subscription_payments (status, created_at ASC);


CREATE TABLE platform_billing_settings (
    id BIGINT PRIMARY KEY,
    bank_name VARCHAR(160) NOT NULL,
    account_holder VARCHAR(160) NOT NULL,
    account_number VARCHAR(120) NOT NULL,
    iban VARCHAR(120),
    instructions VARCHAR(1000),
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT platform_billing_settings_singleton CHECK (id = 1)
);



CREATE TABLE subscription_ezone_payment_intents (
    id BIGSERIAL PRIMARY KEY,
    merchant_id BIGINT NOT NULL,
    subscription_id BIGINT NOT NULL,
    plan_code VARCHAR(40) NOT NULL,
    plan_name VARCHAR(100) NOT NULL,
    duration_months INTEGER NOT NULL CHECK (duration_months > 0),
    amount NUMERIC(19, 2) NOT NULL CHECK (amount > 0),
    currency VARCHAR(3) NOT NULL,
    reference VARCHAR(80) NOT NULL UNIQUE,
    payment_link_id VARCHAR(100) UNIQUE,
    payment_link_url VARCHAR(2048),
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX idx_subscription_ezone_intents_expiry
    ON subscription_ezone_payment_intents (expires_at, created_at ASC);

ALTER TABLE subscription_payments
    DROP CONSTRAINT IF EXISTS subscription_payments_status_check;

ALTER TABLE subscription_payments
    ADD CONSTRAINT subscription_payments_status_check
        CHECK (status IN (
            'AwaitingPayment',
            'AwaitingReview',
            'Paid',
            'Rejected',
            'Cancelled',
            'Expired',
            'Failed'
        ));


ALTER TABLE order_payment_proofs
    ADD COLUMN IF NOT EXISTS object_key VARCHAR(1024);

ALTER TABLE order_payment_proofs
    ALTER COLUMN image_data DROP NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uk_order_payment_proof_object_key
    ON order_payment_proofs (object_key)
    WHERE object_key IS NOT NULL;


-- Webhook bodies are only required while a signed event is being processed.
-- Keep existing history intact, but allow successful/terminal events to redact it.
ALTER TABLE ezone_pay_webhook_events
    ALTER COLUMN raw_payload DROP NOT NULL;


ALTER TABLE ezone_pay_payments
    ALTER COLUMN public_status_token_hash TYPE varchar(64) USING rtrim(public_status_token_hash);

ALTER TABLE ezone_pay_webhook_events
    ALTER COLUMN payload_sha256 TYPE varchar(64) USING rtrim(payload_sha256);

ALTER TABLE subscription_payments
    ALTER COLUMN proof_sha256 TYPE varchar(64) USING rtrim(proof_sha256);
