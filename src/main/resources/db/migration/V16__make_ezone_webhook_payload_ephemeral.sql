-- Webhook bodies are only required while a signed event is being processed.
-- Keep existing history intact, but allow successful/terminal events to redact it.
ALTER TABLE ezone_pay_webhook_events
    ALTER COLUMN raw_payload DROP NOT NULL;
