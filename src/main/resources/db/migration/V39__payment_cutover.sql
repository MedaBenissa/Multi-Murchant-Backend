CREATE TABLE payment_outbox (
    event_id uuid PRIMARY KEY,
    correlation_id uuid NOT NULL,
    payload text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    sent_at timestamptz,
    claim uuid,
    next_attempt timestamptz NOT NULL DEFAULT now(),
    attempts integer NOT NULL DEFAULT 0
);
CREATE INDEX payment_outbox_due ON payment_outbox(next_attempt) WHERE sent_at IS NULL;
CREATE TABLE payment_inbox (
    event_id uuid PRIMARY KEY,
    received_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE checkout_receipts (
    order_id bigint PRIMARY KEY REFERENCES orders(id),
    merchant_id bigint NOT NULL,
    request_key uuid NOT NULL,
    response_ciphertext text NOT NULL,
    state text NOT NULL,
    refunded numeric(19,2) NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (merchant_id,request_key)
);
CREATE TABLE refund_requests (
    merchant_id bigint NOT NULL,
    request_key uuid NOT NULL,
    order_id bigint NOT NULL REFERENCES checkout_receipts(order_id),
    amount numeric(19,2) NOT NULL CHECK (amount > 0),
    state text NOT NULL DEFAULT 'QUEUED',
    PRIMARY KEY (merchant_id,request_key)
);
