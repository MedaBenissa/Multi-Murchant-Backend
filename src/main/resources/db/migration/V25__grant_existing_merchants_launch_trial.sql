-- Grandfather every pre-subscription merchant into the same two-month launch
-- trial as a newly created store. Existing paid subscriptions are untouched.
INSERT INTO merchant_subscriptions (
    merchant_id,
    status,
    trial_started_at,
    trial_ends_at,
    created_at,
    updated_at
)
SELECT
    merchant.id,
    'Trialing',
    NOW(),
    NOW() + INTERVAL '2 months',
    NOW(),
    NOW()
FROM merchants merchant
WHERE NOT EXISTS (
    SELECT 1
    FROM merchant_subscriptions subscription
    WHERE subscription.merchant_id = merchant.id
);
