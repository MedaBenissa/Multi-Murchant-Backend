CREATE TABLE shipments (
    merchant_id bigint NOT NULL,
    order_id bigint NOT NULL,
    tracking_reference text NOT NULL UNIQUE,
    status text NOT NULL CHECK (status IN ('READY','DISPATCHED')),
    PRIMARY KEY (merchant_id,order_id)
);
