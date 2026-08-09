ALTER TABLE orders
    ADD COLUMN IF NOT EXISTS digital_delivery_access_token_hash VARCHAR(64),
    ADD COLUMN IF NOT EXISTS digital_delivery_access_token_expires_at TIMESTAMPTZ;

CREATE UNIQUE INDEX IF NOT EXISTS uk_orders_digital_delivery_access_token_hash
    ON orders (digital_delivery_access_token_hash)
    WHERE digital_delivery_access_token_hash IS NOT NULL;

CREATE TABLE IF NOT EXISTS digital_delivery_otp_challenges (
    id BIGSERIAL PRIMARY KEY,
    order_id BIGINT NOT NULL UNIQUE REFERENCES orders(id) ON DELETE CASCADE,
    code_hmac VARCHAR(64) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    sent_count INTEGER NOT NULL DEFAULT 0,
    send_window_started_at TIMESTAMPTZ NOT NULL,
    verified_at TIMESTAMPTZ,
    reveal_token_hash VARCHAR(64),
    reveal_token_expires_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT chk_digital_delivery_otp_attempt_count CHECK (attempt_count >= 0),
    CONSTRAINT chk_digital_delivery_otp_sent_count CHECK (sent_count >= 0)
);
