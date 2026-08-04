ALTER TABLE erpnext_order_mappings
    ADD COLUMN IF NOT EXISTS remote_sales_invoice_name VARCHAR(255);

CREATE UNIQUE INDEX IF NOT EXISTS uk_erpnext_order_sales_invoice
    ON erpnext_order_mappings (connection_id, remote_sales_invoice_name)
    WHERE remote_sales_invoice_name IS NOT NULL;

ALTER TABLE erpnext_order_mappings
    DROP CONSTRAINT IF EXISTS erpnext_order_mappings_desired_action_check;

ALTER TABLE erpnext_order_mappings
    ADD CONSTRAINT erpnext_order_mappings_desired_action_check
        CHECK (desired_action IN ('Create', 'Fulfill', 'Invoice', 'FulfillAndInvoice', 'Cancel'));
