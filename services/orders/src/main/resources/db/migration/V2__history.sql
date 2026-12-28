-- Historical records cannot enter the live workflow.
CREATE TABLE legacy_orders (
    id bigint PRIMARY KEY,
    merchant_id bigint NOT NULL,
    order_status text,
    payment_status text,
    total numeric
);
