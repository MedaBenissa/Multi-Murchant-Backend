ALTER TABLE product_colors
    ADD COLUMN color_image_url VARCHAR(1000),
    ADD COLUMN color_stock_quantity INTEGER;

-- Existing colors shared the parent product stock. Assign it to the first color
-- so historical catalog availability is preserved until the merchant rebalances it.
UPDATE product_colors colors
SET color_stock_quantity = CASE
    WHEN colors.sort_order = 0 THEN GREATEST(0, products.stock_quantity)
    ELSE 0
END
FROM products
WHERE products.id = colors.product_id;

ALTER TABLE product_colors
    ALTER COLUMN color_stock_quantity SET NOT NULL,
    ADD CONSTRAINT ck_product_colors_stock_non_negative
        CHECK (color_stock_quantity >= 0);
