-- Private R2-backed proofs keep only metadata and an object key in PostgreSQL.
-- image_data remains solely for legacy proofs and must therefore be nullable.
ALTER TABLE order_payment_proofs
    ALTER COLUMN image_data DROP NOT NULL;
