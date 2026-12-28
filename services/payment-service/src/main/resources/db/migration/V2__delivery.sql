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
