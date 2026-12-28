-- Historical records cannot enter the live workflow.
CREATE TABLE legacy_payments (
    id bigint PRIMARY KEY,
    merchant_id bigint NOT NULL,
    order_id bigint,
    amount numeric,
    currency text,
    status text
);
