ALTER TABLE erpnext_order_mappings
    ADD COLUMN remote_delivery_note_name VARCHAR(255);

CREATE UNIQUE INDEX uk_erpnext_order_delivery_note
    ON erpnext_order_mappings (connection_id, remote_delivery_note_name)
    WHERE remote_delivery_note_name IS NOT NULL;
