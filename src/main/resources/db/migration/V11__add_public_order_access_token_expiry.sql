-- This is intentionally separate from the storefront schema adoption migration.
-- Some existing developer databases already recorded an earlier V10 migration.
ALTER TABLE orders
    ADD COLUMN IF NOT EXISTS public_access_token_expires_at TIMESTAMPTZ;
