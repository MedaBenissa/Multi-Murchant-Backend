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

INSERT INTO platform_billing_settings (id, bank_name, account_holder, account_number, iban, instructions, updated_at)
VALUES (1, 'Demo Bank (development only)', 'Platform Commerce', '0000000000', '', 'Use your merchant name and subscription payment reference as the transfer reference.', NOW())
ON CONFLICT (id) DO NOTHING;
