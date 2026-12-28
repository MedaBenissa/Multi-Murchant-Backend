CREATE TABLE event_outbox (
    event_id uuid NOT NULL,
    target text NOT NULL,
    correlation_id uuid NOT NULL,
    payload text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    sent_at timestamptz,
    claim uuid,
    next_attempt timestamptz NOT NULL DEFAULT now(),
    attempts integer NOT NULL DEFAULT 0,
    PRIMARY KEY (event_id,target)
);
CREATE INDEX outbox_due ON event_outbox(next_attempt) WHERE sent_at IS NULL;
CREATE TABLE event_inbox (
    event_id uuid PRIMARY KEY,
    received_at timestamptz NOT NULL DEFAULT now()
);
