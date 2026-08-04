ALTER TABLE erpnext_order_mappings
    DROP CONSTRAINT IF EXISTS erpnext_order_mappings_desired_action_check;

ALTER TABLE erpnext_order_mappings
    ADD CONSTRAINT erpnext_order_mappings_desired_action_check
        CHECK (desired_action IN ('Create', 'Fulfill', 'Cancel'));
