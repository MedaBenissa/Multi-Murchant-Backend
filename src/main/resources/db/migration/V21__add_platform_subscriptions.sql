CREATE TABLE subscription_plans (
    id BIGSERIAL PRIMARY KEY,
    code VARCHAR(40) NOT NULL UNIQUE,
    name VARCHAR(100) NOT NULL,
    duration_months INTEGER NOT NULL CHECK (duration_months > 0),
    price NUMERIC(19, 2) NOT NULL CHECK (price >= 0),
    currency VARCHAR(3) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0
);

INSERT INTO subscription_plans (code, name, duration_months, price, currency, active, created_at, updated_at)
VALUES
    ('ThreeMonths', '3 months', 3, 150.00, 'LYD', TRUE, NOW(), NOW()),
    ('Yearly', 'Yearly', 12, 500.00, 'LYD', TRUE, NOW(), NOW())
ON CONFLICT (code) DO NOTHING;

CREATE TABLE merchant_subscriptions (
    id BIGSERIAL PRIMARY KEY,
    merchant_id BIGINT NOT NULL UNIQUE REFERENCES merchants(id) ON DELETE CASCADE,
    status VARCHAR(30) NOT NULL,
    trial_started_at TIMESTAMPTZ NOT NULL,
    trial_ends_at TIMESTAMPTZ NOT NULL,
    current_period_ends_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX idx_merchant_subscriptions_expiry ON merchant_subscriptions (status, trial_ends_at, current_period_ends_at);

-- Existing stores receive the same launch trial rather than becoming inaccessible
-- immediately when this feature is deployed.
INSERT INTO merchant_subscriptions (merchant_id, status, trial_started_at, trial_ends_at, created_at, updated_at)
SELECT id, 'Trialing', NOW(), NOW() + INTERVAL '2 months', NOW(), NOW()
FROM merchants
ON CONFLICT (merchant_id) DO NOTHING;

CREATE TABLE subscription_payments (
    id BIGSERIAL PRIMARY KEY,
    merchant_id BIGINT NOT NULL REFERENCES merchants(id) ON DELETE CASCADE,
    subscription_id BIGINT NOT NULL REFERENCES merchant_subscriptions(id) ON DELETE CASCADE,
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
    reviewed_by_user_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX idx_subscription_payments_merchant ON subscription_payments (merchant_id, created_at DESC);
CREATE INDEX idx_subscription_payments_review ON subscription_payments (status, created_at ASC);
