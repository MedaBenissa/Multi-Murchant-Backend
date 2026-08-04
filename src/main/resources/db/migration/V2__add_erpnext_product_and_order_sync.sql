CREATE TABLE erpnext_product_mappings (
    id BIGSERIAL PRIMARY KEY,
    merchant_id BIGINT NOT NULL,
    connection_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    remote_item_code VARCHAR(140) NOT NULL,
    last_remote_modified TIMESTAMPTZ,
    last_synced_at TIMESTAMPTZ NOT NULL,
    remote_snapshot_hash CHAR(64) NOT NULL,
    platform_snapshot_hash CHAR(64) NOT NULL,
    sync_status VARCHAR(40) NOT NULL,
    conflict_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_erpnext_product_remote UNIQUE (connection_id, remote_item_code),
    CONSTRAINT uk_erpnext_product_local UNIQUE (merchant_id, product_id),
    CONSTRAINT fk_erpnext_product_merchant
        FOREIGN KEY (merchant_id) REFERENCES merchants(id) ON DELETE CASCADE,
    CONSTRAINT fk_erpnext_product_connection
        FOREIGN KEY (connection_id) REFERENCES erpnext_connections(id) ON DELETE CASCADE,
    CONSTRAINT fk_erpnext_product_product
        FOREIGN KEY (product_id) REFERENCES products(id) ON DELETE CASCADE
);

CREATE INDEX idx_erpnext_product_mapping_merchant
    ON erpnext_product_mappings (merchant_id, sync_status);

CREATE TABLE erpnext_order_mappings (
    id BIGSERIAL PRIMARY KEY,
    merchant_id BIGINT NOT NULL,
    connection_id BIGINT NOT NULL,
    order_id BIGINT NOT NULL,
    remote_sales_order_name VARCHAR(255),
    desired_action VARCHAR(40) NOT NULL,
    sync_status VARCHAR(40) NOT NULL,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL,
    last_attempt_at TIMESTAMPTZ,
    last_synced_at TIMESTAMPTZ,
    error_code VARCHAR(100),
    error_message VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_erpnext_order_local UNIQUE (merchant_id, order_id),
    CONSTRAINT uk_erpnext_order_remote UNIQUE (connection_id, remote_sales_order_name),
    CONSTRAINT fk_erpnext_order_merchant
        FOREIGN KEY (merchant_id) REFERENCES merchants(id) ON DELETE CASCADE,
    CONSTRAINT fk_erpnext_order_connection
        FOREIGN KEY (connection_id) REFERENCES erpnext_connections(id) ON DELETE CASCADE,
    CONSTRAINT fk_erpnext_order_order
        FOREIGN KEY (order_id) REFERENCES orders(id) ON DELETE CASCADE
);

CREATE INDEX idx_erpnext_order_queue
    ON erpnext_order_mappings (sync_status, next_attempt_at, created_at);
