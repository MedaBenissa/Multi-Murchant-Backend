-- Align historical fixed-width hash columns with their VARCHAR JPA mappings.
ALTER TABLE erpnext_product_mappings
    ALTER COLUMN platform_snapshot_hash TYPE varchar(64) USING rtrim(platform_snapshot_hash),
    ALTER COLUMN remote_snapshot_hash TYPE varchar(64) USING rtrim(remote_snapshot_hash);

ALTER TABLE ezone_pay_payments
    ALTER COLUMN public_status_token_hash TYPE varchar(64) USING rtrim(public_status_token_hash);

ALTER TABLE ezone_pay_webhook_events
    ALTER COLUMN payload_sha256 TYPE varchar(64) USING rtrim(payload_sha256);

ALTER TABLE subscription_payments
    ALTER COLUMN proof_sha256 TYPE varchar(64) USING rtrim(proof_sha256);
