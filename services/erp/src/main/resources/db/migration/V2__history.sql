-- Historical records cannot enter the live workflow.
CREATE TABLE legacy_mappings (
    id bigint PRIMARY KEY,
    merchant_id bigint NOT NULL,
    order_id bigint,
    sync_status text
);
