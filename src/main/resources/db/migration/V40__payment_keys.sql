CREATE TABLE submitted_payment_keys (
    merchant_id bigint NOT NULL,
    operation_id uuid NOT NULL,
    PRIMARY KEY (merchant_id,operation_id)
);
INSERT INTO submitted_payment_keys
    SELECT merchant_id,request_key FROM checkout_receipts WHERE state <> 'LOCAL'
    UNION SELECT merchant_id,request_key FROM refund_requests;
