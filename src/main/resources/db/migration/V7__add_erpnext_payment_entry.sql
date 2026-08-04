ALTER TABLE erpnext_connections
    ADD COLUMN IF NOT EXISTS selected_payment_mode VARCHAR(255),
    ADD COLUMN IF NOT EXISTS selected_receiving_account VARCHAR(255),
    ADD COLUMN IF NOT EXISTS selected_receiving_account_currency VARCHAR(20);

ALTER TABLE erpnext_order_mappings
    ADD COLUMN IF NOT EXISTS remote_payment_entry_name VARCHAR(255);

CREATE UNIQUE INDEX IF NOT EXISTS uk_erpnext_order_payment_entry
    ON erpnext_order_mappings (connection_id, remote_payment_entry_name)
    WHERE remote_payment_entry_name IS NOT NULL;
