CREATE TABLE erpnext_connections (
    id BIGSERIAL PRIMARY KEY,
    merchant_id BIGINT NOT NULL UNIQUE,
    base_url VARCHAR(2048) NOT NULL,
    oauth_client_id VARCHAR(255) NOT NULL,
    encrypted_access_token TEXT NOT NULL,
    encrypted_refresh_token TEXT,
    access_token_expires_at TIMESTAMPTZ,
    granted_scope VARCHAR(1000),
    remote_user_id VARCHAR(255) NOT NULL,
    remote_user_email VARCHAR(320),
    remote_user_name VARCHAR(255),
    status VARCHAR(40) NOT NULL,
    last_verified_at TIMESTAMPTZ NOT NULL,
    last_sync_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_erpnext_connection_merchant
        FOREIGN KEY (merchant_id) REFERENCES merchants(id) ON DELETE CASCADE,
    CONSTRAINT ck_erpnext_connection_https
        CHECK (base_url LIKE 'https://%')
);

CREATE TABLE erpnext_oauth_states (
    id BIGSERIAL PRIMARY KEY,
    state_hash CHAR(64) NOT NULL UNIQUE,
    merchant_id BIGINT NOT NULL,
    auth_provider_subject VARCHAR(255) NOT NULL,
    base_url VARCHAR(2048) NOT NULL,
    oauth_client_id VARCHAR(255) NOT NULL,
    redirect_uri VARCHAR(2048) NOT NULL,
    encrypted_code_verifier TEXT NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_erpnext_oauth_state_merchant
        FOREIGN KEY (merchant_id) REFERENCES merchants(id) ON DELETE CASCADE,
    CONSTRAINT ck_erpnext_oauth_state_https
        CHECK (base_url LIKE 'https://%')
);

CREATE INDEX idx_erpnext_oauth_states_expiry
    ON erpnext_oauth_states (expires_at)
    WHERE consumed_at IS NULL;

CREATE TABLE erpnext_sync_jobs (
    id BIGSERIAL PRIMARY KEY,
    merchant_id BIGINT NOT NULL,
    connection_id BIGINT,
    job_type VARCHAR(60) NOT NULL,
    status VARCHAR(40) NOT NULL,
    requested_by_subject VARCHAR(255) NOT NULL,
    processed_count INTEGER NOT NULL DEFAULT 0,
    created_count INTEGER NOT NULL DEFAULT 0,
    updated_count INTEGER NOT NULL DEFAULT 0,
    conflict_count INTEGER NOT NULL DEFAULT 0,
    failed_count INTEGER NOT NULL DEFAULT 0,
    error_code VARCHAR(100),
    error_message VARCHAR(500),
    started_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_erpnext_sync_job_merchant
        FOREIGN KEY (merchant_id) REFERENCES merchants(id) ON DELETE CASCADE,
    CONSTRAINT fk_erpnext_sync_job_connection
        FOREIGN KEY (connection_id) REFERENCES erpnext_connections(id) ON DELETE SET NULL
);

CREATE INDEX idx_erpnext_sync_jobs_merchant_created
    ON erpnext_sync_jobs (merchant_id, created_at DESC);
