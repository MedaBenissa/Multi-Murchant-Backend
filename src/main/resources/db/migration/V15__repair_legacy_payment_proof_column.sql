-- Some existing local databases recorded the private-storage migration before
-- their legacy constraint changed. New R2-backed proofs intentionally have no
-- database byte payload, so keep this historical fallback column nullable.
ALTER TABLE order_payment_proofs
    ALTER COLUMN image_data DROP NOT NULL;
