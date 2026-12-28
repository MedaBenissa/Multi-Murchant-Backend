-- Created locally with the inbox transaction. No exports are triggered by a replay.
CREATE TABLE partner_exports (
    merchant_id bigint NOT NULL, order_id bigint NOT NULL, currency text NOT NULL,
    items text NOT NULL, reference uuid NOT NULL UNIQUE,
    state text NOT NULL DEFAULT 'READY' CHECK (state IN ('READY','REVIEW','EXPORTED')),
    remote_id text, updated_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (merchant_id, order_id)
);
