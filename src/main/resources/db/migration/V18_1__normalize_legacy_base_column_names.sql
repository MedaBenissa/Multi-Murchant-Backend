-- The original baseline was exported from Hibernate metadata. PostgreSQL folds
-- unquoted camel-case identifiers to lowercase, while Spring's physical naming
-- strategy uses snake_case. Normalize those initial columns before migrations
-- that reference the canonical names (notably product stock in V19).
ALTER TABLE merchants RENAME COLUMN contactemail TO contact_email;
ALTER TABLE merchants RENAME COLUMN contactphone TO contact_phone;
ALTER TABLE merchants RENAME COLUMN currencycode TO currency_code;
ALTER TABLE merchants RENAME COLUMN merchantstatus TO merchant_status;

ALTER TABLE orders RENAME COLUMN customeremail TO customer_email;
ALTER TABLE orders RENAME COLUMN customername TO customer_name;
ALTER TABLE orders RENAME COLUMN customerphone TO customer_phone;

ALTER TABLE products RENAME COLUMN createdat TO created_at;
ALTER TABLE products RENAME COLUMN productstatus TO product_status;
ALTER TABLE products RENAME COLUMN stockquantity TO stock_quantity;
ALTER TABLE products RENAME COLUMN updatedat TO updated_at;
