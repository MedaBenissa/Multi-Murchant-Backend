CREATE TABLE IF NOT EXISTS merchant_payment_settings (
    merchant_id BIGINT PRIMARY KEY,
    cash_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    bank_transfer_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    bank_name VARCHAR(120),
    account_holder_name VARCHAR(160),
    account_number VARCHAR(80),
    iban VARCHAR(80),
    transfer_instructions VARCHAR(1000),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_merchant_payment_settings_merchant
        FOREIGN KEY (merchant_id) REFERENCES merchants(id) ON DELETE CASCADE
);

ALTER TABLE orders
    ADD COLUMN IF NOT EXISTS payment_method VARCHAR(30);

UPDATE orders
SET payment_method = COALESCE(payment_method, 'Cash');

ALTER TABLE orders
    ALTER COLUMN payment_method SET DEFAULT 'Cash',
    ALTER COLUMN payment_method SET NOT NULL;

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
    CONSTRAINT fk_order_payment_proof_order
        FOREIGN KEY (order_id) REFERENCES orders(id) ON DELETE CASCADE,
    CONSTRAINT fk_order_payment_proof_merchant
        FOREIGN KEY (merchant_id) REFERENCES merchants(id) ON DELETE CASCADE,
    CONSTRAINT fk_order_payment_proof_reviewer
        FOREIGN KEY (reviewed_by_user_id) REFERENCES users(id) ON DELETE SET NULL,
    CONSTRAINT chk_order_payment_proof_size
        CHECK (file_size > 0 AND file_size <= 5242880),
    CONSTRAINT chk_order_payment_proof_type
        CHECK (content_type IN ('image/jpeg', 'image/png'))
);

CREATE INDEX IF NOT EXISTS idx_order_payment_proofs_merchant_uploaded
    ON order_payment_proofs (merchant_id, uploaded_at DESC);
