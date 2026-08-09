ALTER TABLE order_payment_proofs
    ADD COLUMN IF NOT EXISTS object_key VARCHAR(1024);

ALTER TABLE order_payment_proofs
    ALTER COLUMN image_data DROP NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uk_order_payment_proof_object_key
    ON order_payment_proofs (object_key)
    WHERE object_key IS NOT NULL;
