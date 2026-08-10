-- Bank-transfer checkouts are created in AwaitingReview until the merchant
-- verifies the uploaded proof. The initial schema predated that state.
ALTER TABLE orders
    DROP CONSTRAINT IF EXISTS orders_payment_status_check;

ALTER TABLE orders
    ADD CONSTRAINT orders_payment_status_check
        CHECK (payment_status IN (
            'Pending',
            'AwaitingReview',
            'Paid',
            'Failed',
            'Refunded',
            'Cancelled'
        ));
