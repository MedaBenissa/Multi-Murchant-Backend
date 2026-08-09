-- An Ezone checkout link is only an intent.  A subscription payment is inserted
-- after Ezone has confirmed a successful transaction.
CREATE TABLE subscription_ezone_payment_intents (
    id BIGSERIAL PRIMARY KEY,
    merchant_id BIGINT NOT NULL REFERENCES merchants(id) ON DELETE CASCADE,
    subscription_id BIGINT NOT NULL REFERENCES merchant_subscriptions(id) ON DELETE CASCADE,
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

-- Preserve outstanding links created by the previous implementation, but move
-- them out of payment history. They remain locked checkout intents until they
-- are paid or expire.
INSERT INTO subscription_ezone_payment_intents (
    merchant_id, subscription_id, plan_code, plan_name, duration_months, amount,
    currency, reference, payment_link_id, payment_link_url, expires_at,
    created_at, updated_at, version
)
SELECT merchant_id, subscription_id, plan_code, plan_name, duration_months, amount,
       currency, reference, payment_link_id, payment_link_url, expires_at,
       created_at, updated_at, version
FROM subscription_payments
WHERE payment_method = 'EzonePay' AND status = 'AwaitingPayment'
ON CONFLICT (reference) DO NOTHING;

DELETE FROM subscription_payments
WHERE payment_method = 'EzonePay' AND status = 'AwaitingPayment';
