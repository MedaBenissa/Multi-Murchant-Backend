CREATE TABLE emails (
    operation uuid PRIMARY KEY,
    merchant_id bigint NOT NULL,
    order_id bigint NOT NULL,
    recipient text NOT NULL,
    subject text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX order_emails ON emails(merchant_id,order_id);
