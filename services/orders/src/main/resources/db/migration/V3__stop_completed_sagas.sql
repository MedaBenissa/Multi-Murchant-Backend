-- Terminal operations leave the recovery queue permanently.
ALTER TABLE checkouts ALTER COLUMN due DROP NOT NULL;
ALTER TABLE checkouts ADD CONSTRAINT due_only_for_live_work CHECK (
    (due IS NULL) = (state IN ('CANCELLED','CONFIRMED','REFUNDED','REFUND_DECLINED'))
);
