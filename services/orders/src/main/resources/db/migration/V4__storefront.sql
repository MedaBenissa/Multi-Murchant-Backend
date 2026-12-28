ALTER TABLE checkouts
    ADD COLUMN shop_slug text,
    ADD COLUMN token_hash text,
    ADD COLUMN delivery text,
    ADD COLUMN snapshot text;
