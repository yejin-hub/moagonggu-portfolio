ALTER TABLE group_buy_logistics
    ADD COLUMN recipient_deadline TIMESTAMPTZ;

ALTER TABLE shipments
    ADD COLUMN recipient_status VARCHAR(32) NOT NULL DEFAULT 'WAITING',
    ADD COLUMN recipient_submitted_at TIMESTAMPTZ,
    ADD COLUMN recipient_revision INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN recipient_review_required BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN late_submission_allowed BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN settlement_excluded_at TIMESTAMPTZ,
    ADD COLUMN settlement_excluded_by UUID REFERENCES users(id),
    ADD COLUMN settlement_exclusion_reason VARCHAR(500),
    ADD COLUMN reminder_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN last_reminded_at TIMESTAMPTZ;

-- Keep legacy destinations usable while distinguishing them from shipments that only
-- existed as empty PREPARING records.
UPDATE shipments
SET recipient_status = 'SUBMITTED',
    recipient_submitted_at = COALESCE(updated_at, created_at),
    recipient_revision = 1
WHERE recipient_name IS NOT NULL
  AND recipient_phone IS NOT NULL
  AND (
      (COALESCE(delivery_method, 'HOME') = 'HOME' AND postal_code IS NOT NULL AND address_line1 IS NOT NULL)
      OR (delivery_method IN ('CU_HALF', 'GS_HALF') AND store_name IS NOT NULL AND store_address IS NOT NULL)
  );

ALTER TABLE shipments
    ADD CONSTRAINT ck_shipments_recipient_status CHECK (
        recipient_status IN ('WAITING', 'SUBMITTED', 'OVERDUE', 'SETTLEMENT_EXCLUDED')
    ),
    ADD CONSTRAINT ck_shipments_recipient_revision CHECK (recipient_revision >= 0),
    ADD CONSTRAINT ck_shipments_reminder_count CHECK (reminder_count >= 0),
    ADD CONSTRAINT ck_shipments_recipient_submission CHECK (
        (recipient_status = 'WAITING' AND recipient_submitted_at IS NULL)
        OR (recipient_status = 'OVERDUE' AND recipient_submitted_at IS NULL)
        OR (recipient_status = 'SUBMITTED' AND recipient_submitted_at IS NOT NULL AND recipient_revision > 0)
        OR recipient_status = 'SETTLEMENT_EXCLUDED'
    ),
    ADD CONSTRAINT ck_shipments_settlement_exclusion CHECK (
        (recipient_status = 'SETTLEMENT_EXCLUDED'
            AND settlement_excluded_at IS NOT NULL
            AND settlement_excluded_by IS NOT NULL
            AND settlement_exclusion_reason IS NOT NULL
            AND length(trim(settlement_exclusion_reason)) > 0)
        OR (recipient_status <> 'SETTLEMENT_EXCLUDED'
            AND settlement_excluded_at IS NULL
            AND settlement_excluded_by IS NULL
            AND settlement_exclusion_reason IS NULL)
    );

CREATE INDEX ix_shipments_recipient_collection
    ON shipments(recipient_status, last_reminded_at);
