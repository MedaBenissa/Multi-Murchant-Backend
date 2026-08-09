CREATE TABLE storefront_custom_domains (
    id BIGSERIAL PRIMARY KEY,
    merchant_id BIGINT NOT NULL REFERENCES merchants(id) ON DELETE CASCADE,
    hostname VARCHAR(253) NOT NULL,
    status VARCHAR(40) NOT NULL,
    provider_hostname_id VARCHAR(120),
    verification_target VARCHAR(512),
    verification_requested_at TIMESTAMPTZ,
    verified_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_storefront_custom_domains_hostname UNIQUE (hostname),
    CONSTRAINT chk_storefront_custom_domains_hostname_lowercase CHECK (hostname = lower(hostname))
);

CREATE INDEX idx_storefront_custom_domains_merchant
    ON storefront_custom_domains (merchant_id, created_at DESC);

CREATE INDEX idx_storefront_custom_domains_status
    ON storefront_custom_domains (status, created_at ASC);
