-- Historical records cannot enter the live workflow.
CREATE TABLE legacy_notifications (
    id bigint PRIMARY KEY,
    merchant_id bigint NOT NULL,
    order_id bigint,
    kind text
);
