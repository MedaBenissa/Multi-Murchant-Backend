ALTER TABLE orders
    ADD COLUMN IF NOT EXISTS destination_google_maps_url VARCHAR(2048);

-- Lets the expiry worker find old, unreviewed bank-transfer orders without
-- repeatedly scanning the complete order history.
CREATE INDEX IF NOT EXISTS idx_orders_bank_transfer_expiry
    ON orders (payment_method, payment_status, order_status, created_at);
