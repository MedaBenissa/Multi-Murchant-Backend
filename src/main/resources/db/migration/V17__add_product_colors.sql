CREATE TABLE product_colors (
    product_id BIGINT NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    sort_order INTEGER NOT NULL,
    color_name VARCHAR(80) NOT NULL,
    color_hex VARCHAR(7) NOT NULL,
    PRIMARY KEY (product_id, sort_order),
    CONSTRAINT ck_product_colors_hex CHECK (color_hex ~ '^#[0-9A-F]{6}$')
);
