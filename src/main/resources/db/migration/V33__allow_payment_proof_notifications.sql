-- Payment-proof submission was added after the original notification type
-- constraint. Keep the database constraint aligned with the application enum.
ALTER TABLE merchant_notifications
    DROP CONSTRAINT IF EXISTS merchant_notifications_type_check;

ALTER TABLE merchant_notifications
    ADD CONSTRAINT merchant_notifications_type_check
        CHECK (type IN (
            'ORDER_RECEIVED',
            'ORDER_CONFIRMED',
            'ORDER_COMPLETED',
            'ORDER_CANCELLED',
            'PAYMENT_PROOF_SUBMITTED',
            'PAYMENT_PAID',
            'PAYMENT_FAILED',
            'PAYMENT_REFUNDED',
            'DARB_SHIPMENT_CREATED',
            'DARB_SHIPMENT_FAILED',
            'DARB_SHIPMENT_CANCELLED',
            'DARB_SHIPMENT_STATUS_UPDATED'
        ));
