-- Phone is required for every checkout. The NOT VALID constraint preserves
-- historical records created during the brief optional-phone period while
-- enforcing the rule for every new or updated order.
ALTER TABLE orders
    ADD CONSTRAINT orders_customer_phone_required
        CHECK (customer_phone IS NOT NULL AND btrim(customer_phone) <> '') NOT VALID;
