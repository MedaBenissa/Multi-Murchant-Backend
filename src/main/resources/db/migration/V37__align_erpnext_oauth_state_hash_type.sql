-- Align the historical initial schema with the JPA mapping.
-- CHAR(64) is blank-padded by PostgreSQL; VARCHAR(64) is the application contract.
ALTER TABLE erpnext_oauth_states
    ALTER COLUMN state_hash TYPE varchar(64) USING rtrim(state_hash);
