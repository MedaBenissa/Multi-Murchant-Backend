CREATE TABLE entries (
    operation uuid PRIMARY KEY,
    merchant_id bigint NOT NULL,
    order_id bigint NOT NULL,
    document_type text NOT NULL CHECK (document_type IN ('INVOICE','CREDIT')),
    amount numeric(19,2) NOT NULL CHECK (amount>0),
    currency text NOT NULL CHECK (currency ~ '^[A-Z]{3}$')
);
CREATE UNIQUE INDEX one_invoice ON entries(merchant_id,order_id) WHERE document_type='INVOICE';
CREATE INDEX order_entries ON entries(merchant_id,order_id);
