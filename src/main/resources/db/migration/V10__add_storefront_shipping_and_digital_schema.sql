-- Schema previously created by Hibernate's ddl-auto. Keep this migration
-- idempotent so existing developer databases can be adopted safely.

ALTER TABLE products
    ADD COLUMN IF NOT EXISTS product_type VARCHAR(30),
    ADD COLUMN IF NOT EXISTS digital_delivery_type VARCHAR(30),
    ADD COLUMN IF NOT EXISTS digital_instructions VARCHAR(4000),
    ADD COLUMN IF NOT EXISTS width_cm NUMERIC(19, 2),
    ADD COLUMN IF NOT EXISTS height_cm NUMERIC(19, 2),
    ADD COLUMN IF NOT EXISTS length_cm NUMERIC(19, 2),
    ADD COLUMN IF NOT EXISTS fragile BOOLEAN,
    ADD COLUMN IF NOT EXISTS allow_inspection BOOLEAN,
    ADD COLUMN IF NOT EXISTS allow_testing BOOLEAN;

UPDATE products
SET product_type = COALESCE(product_type, 'Physical'),
    width_cm = COALESCE(width_cm, 10.00),
    height_cm = COALESCE(height_cm, 10.00),
    length_cm = COALESCE(length_cm, 10.00),
    fragile = COALESCE(fragile, FALSE),
    allow_inspection = COALESCE(allow_inspection, FALSE),
    allow_testing = COALESCE(allow_testing, FALSE);

ALTER TABLE products
    ALTER COLUMN product_type SET NOT NULL,
    ALTER COLUMN width_cm SET NOT NULL,
    ALTER COLUMN height_cm SET NOT NULL,
    ALTER COLUMN length_cm SET NOT NULL,
    ALTER COLUMN fragile SET NOT NULL,
    ALTER COLUMN allow_inspection SET NOT NULL,
    ALTER COLUMN allow_testing SET NOT NULL;

ALTER TABLE order_items
    ADD COLUMN IF NOT EXISTS product_type VARCHAR(30),
    ADD COLUMN IF NOT EXISTS digital_instructions VARCHAR(4000),
    ADD COLUMN IF NOT EXISTS width_cm NUMERIC(19, 2),
    ADD COLUMN IF NOT EXISTS height_cm NUMERIC(19, 2),
    ADD COLUMN IF NOT EXISTS length_cm NUMERIC(19, 2),
    ADD COLUMN IF NOT EXISTS fragile BOOLEAN,
    ADD COLUMN IF NOT EXISTS allow_inspection BOOLEAN,
    ADD COLUMN IF NOT EXISTS allow_testing BOOLEAN;

UPDATE order_items
SET product_type = COALESCE(product_type, 'Physical'),
    width_cm = COALESCE(width_cm, 10.00),
    height_cm = COALESCE(height_cm, 10.00),
    length_cm = COALESCE(length_cm, 10.00),
    fragile = COALESCE(fragile, FALSE),
    allow_inspection = COALESCE(allow_inspection, FALSE),
    allow_testing = COALESCE(allow_testing, FALSE);

ALTER TABLE order_items
    ALTER COLUMN product_type SET NOT NULL,
    ALTER COLUMN width_cm SET NOT NULL,
    ALTER COLUMN height_cm SET NOT NULL,
    ALTER COLUMN length_cm SET NOT NULL,
    ALTER COLUMN fragile SET NOT NULL,
    ALTER COLUMN allow_inspection SET NOT NULL,
    ALTER COLUMN allow_testing SET NOT NULL;

ALTER TABLE orders
    ADD COLUMN IF NOT EXISTS shipping_provider VARCHAR(40),
    ADD COLUMN IF NOT EXISTS shipping_service_id VARCHAR(255),
    ADD COLUMN IF NOT EXISTS shipping_payment_by VARCHAR(20),
    ADD COLUMN IF NOT EXISTS shipping_currency VARCHAR(10),
    ADD COLUMN IF NOT EXISTS shipping_quoted_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS destination_branch_id VARCHAR(255),
    ADD COLUMN IF NOT EXISTS destination_country_code VARCHAR(3),
    ADD COLUMN IF NOT EXISTS destination_city VARCHAR(100),
    ADD COLUMN IF NOT EXISTS destination_area VARCHAR(100),
    ADD COLUMN IF NOT EXISTS destination_address VARCHAR(500),
    ADD COLUMN IF NOT EXISTS destination_latitude NUMERIC(10, 7),
    ADD COLUMN IF NOT EXISTS destination_longitude NUMERIC(10, 7),
    ADD COLUMN IF NOT EXISTS public_access_token_hash VARCHAR(64),
    ADD COLUMN IF NOT EXISTS public_access_token_expires_at TIMESTAMPTZ;

CREATE UNIQUE INDEX IF NOT EXISTS uk_orders_public_access_token_hash
    ON orders (public_access_token_hash)
    WHERE public_access_token_hash IS NOT NULL;

CREATE TABLE IF NOT EXISTS digital_product_codes (
    id BIGSERIAL PRIMARY KEY,
    product_id BIGINT NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    merchant_id BIGINT NOT NULL REFERENCES merchants(id) ON DELETE CASCADE,
    encrypted_code TEXT NOT NULL,
    code_hash VARCHAR(64) NOT NULL,
    code_hint VARCHAR(32) NOT NULL,
    status VARCHAR(30) NOT NULL,
    reserved_order_id BIGINT,
    reserved_at TIMESTAMPTZ,
    delivered_order_id BIGINT,
    delivered_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_digital_product_code_hash UNIQUE (merchant_id, code_hash)
);

CREATE INDEX IF NOT EXISTS idx_digital_code_product_status
    ON digital_product_codes (product_id, status, id);
CREATE INDEX IF NOT EXISTS idx_digital_code_reserved_order
    ON digital_product_codes (reserved_order_id);
CREATE INDEX IF NOT EXISTS idx_digital_code_delivered_order
    ON digital_product_codes (delivered_order_id);

CREATE TABLE IF NOT EXISTS darb_assabil_connections (
    id BIGSERIAL PRIMARY KEY,
    merchant_id BIGINT NOT NULL UNIQUE REFERENCES merchants(id) ON DELETE CASCADE,
    base_url VARCHAR(2048) NOT NULL,
    account_id VARCHAR(255) NOT NULL,
    api_version VARCHAR(40) NOT NULL,
    encrypted_api_key TEXT NOT NULL,
    status VARCHAR(40) NOT NULL,
    last_verified_at TIMESTAMPTZ NOT NULL,
    last_error_code VARCHAR(100),
    last_error_message VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS darb_assabil_settings (
    id BIGSERIAL PRIMARY KEY,
    merchant_id BIGINT NOT NULL UNIQUE REFERENCES merchants(id) ON DELETE CASCADE,
    origin_country_code VARCHAR(3) NOT NULL,
    origin_city VARCHAR(100) NOT NULL,
    origin_area VARCHAR(100) NOT NULL,
    origin_address VARCHAR(255),
    origin_latitude NUMERIC(10, 7),
    origin_longitude NUMERIC(10, 7),
    default_service_id VARCHAR(255),
    default_payment_by VARCHAR(20) NOT NULL DEFAULT 'Sender',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS darb_assabil_shipments (
    id BIGSERIAL PRIMARY KEY,
    merchant_id BIGINT NOT NULL REFERENCES merchants(id) ON DELETE CASCADE,
    order_id BIGINT NOT NULL UNIQUE REFERENCES orders(id) ON DELETE CASCADE,
    status VARCHAR(30) NOT NULL,
    remote_contact_id VARCHAR(255),
    remote_shipment_id VARCHAR(255),
    remote_reference VARCHAR(255),
    remote_status VARCHAR(80),
    attempt_count INTEGER NOT NULL DEFAULT 0,
    last_error_code VARCHAR(120),
    last_error_message VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0
);
