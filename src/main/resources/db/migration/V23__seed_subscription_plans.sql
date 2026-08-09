-- Defensive seed for databases where Hibernate created the table before the
-- subscription migration was introduced. Existing admin-managed plans remain
-- untouched.
INSERT INTO subscription_plans (code, name, duration_months, price, currency, active, created_at, updated_at)
VALUES
    ('ThreeMonths', '3 months', 3, 150.00, 'LYD', TRUE, NOW(), NOW()),
    ('Yearly', 'Yearly', 12, 500.00, 'LYD', TRUE, NOW(), NOW())
ON CONFLICT (code) DO NOTHING;
