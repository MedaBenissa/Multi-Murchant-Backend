-- Existing operations were all created against the local simulator.
ALTER TABLE operations
    ADD COLUMN provider text NOT NULL DEFAULT 'simulator' CHECK (provider IN ('simulator','stripe')),
    ADD COLUMN external_id text,
    ADD COLUMN payment_intent text,
    ADD COLUMN checkout_url text;
CREATE UNIQUE INDEX one_provider_object ON operations(provider, external_id) WHERE external_id IS NOT NULL;
CREATE UNIQUE INDEX one_stripe_key ON operations(operation_id) WHERE provider='stripe';
