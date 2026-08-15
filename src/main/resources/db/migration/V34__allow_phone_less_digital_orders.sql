-- Digital-only orders are delivered through the verified email flow and do
-- not require a delivery phone number. Physical checkout still validates a
-- phone number before an order can be created.
ALTER TABLE orders
    ALTER COLUMN customer_phone DROP NOT NULL;
