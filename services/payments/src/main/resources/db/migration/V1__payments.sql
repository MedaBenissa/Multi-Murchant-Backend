CREATE TABLE operations (
    merchant_id bigint NOT NULL CHECK (merchant_id > 0),
    operation_id uuid NOT NULL,
    kind text NOT NULL CHECK (kind IN ('CAPTURE','REFUND')),
    subject text NOT NULL CHECK (subject IN ('ORDER','SUBSCRIPTION')),
    subject_id bigint NOT NULL CHECK (subject_id > 0),
    capture_id uuid NOT NULL,
    amount numeric(19,2) NOT NULL CHECK (amount > 0),
    currency varchar(3) NOT NULL,
    request_hash text NOT NULL,
    response text NOT NULL,
    http_status integer NOT NULL,
    state text NOT NULL CHECK (state IN ('QUEUED','UNKNOWN','SUCCEEDED','DECLINED','REVIEW')),
    correlation_id uuid NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    next_attempt timestamptz NOT NULL DEFAULT now(),
    claim uuid,
    attempts integer NOT NULL DEFAULT 0,
    PRIMARY KEY (merchant_id, operation_id),
    FOREIGN KEY (merchant_id,capture_id) REFERENCES operations (merchant_id,operation_id)
);
CREATE UNIQUE INDEX one_capture ON operations(merchant_id,subject,subject_id) WHERE kind='CAPTURE';
CREATE INDEX refund_totals ON operations(merchant_id,capture_id) WHERE kind='REFUND';
CREATE INDEX due_operations ON operations(next_attempt) WHERE state IN ('QUEUED','UNKNOWN');
