-- Additive only. Existing cancellation records remain unknown (NULL).
ALTER TABLE orders ADD COLUMN cancellation_reason VARCHAR(500), ADD COLUMN cancelled_at TIMESTAMPTZ;
