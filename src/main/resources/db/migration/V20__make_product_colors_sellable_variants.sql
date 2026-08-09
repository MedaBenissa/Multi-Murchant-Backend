ALTER TABLE product_colors
    ADD COLUMN color_image_urls TEXT NOT NULL DEFAULT '[]',
    ADD COLUMN color_price NUMERIC(19, 2),
    ADD COLUMN color_unit_cost NUMERIC(19, 2),
    ADD COLUMN color_sku VARCHAR(120);

-- Existing color options retain the product's commercial values and their
-- one image becomes the first entry in the new per-variant gallery.
UPDATE product_colors colors
SET color_image_urls = CASE
        WHEN colors.color_image_url IS NULL OR BTRIM(colors.color_image_url) = '' THEN '[]'
        ELSE jsonb_build_array(colors.color_image_url)::text
    END,
    color_price = products.price,
    color_unit_cost = products.unit_cost
FROM products
WHERE products.id = colors.product_id;

ALTER TABLE product_colors
    ALTER COLUMN color_price SET NOT NULL,
    DROP COLUMN color_image_url;

ALTER TABLE order_items
    ADD COLUMN color_image_url VARCHAR(1000),
    ADD COLUMN color_sku VARCHAR(120);
