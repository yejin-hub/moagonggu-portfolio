ALTER TABLE second_payments
    ADD COLUMN payment_reported_at TIMESTAMPTZ,
    ADD COLUMN payment_reported_by UUID REFERENCES users(id),
    ADD CONSTRAINT ck_second_payment_report_pair CHECK (
        (payment_reported_at IS NULL AND payment_reported_by IS NULL)
        OR (payment_reported_at IS NOT NULL AND payment_reported_by IS NOT NULL)
    );

CREATE INDEX ix_second_payments_reported
    ON second_payments(batch_id, payment_reported_at)
    WHERE payment_reported_at IS NOT NULL;

CREATE TABLE member_notifications (
    id UUID PRIMARY KEY,
    recipient_id UUID NOT NULL REFERENCES users(id),
    event_key VARCHAR(180) NOT NULL UNIQUE,
    title VARCHAR(120) NOT NULL,
    content VARCHAR(500) NOT NULL,
    target_path VARCHAR(500) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    read_at TIMESTAMPTZ,
    CONSTRAINT ck_member_notification_target CHECK (
        left(target_path, 1) = '/' AND left(target_path, 2) <> '//'
    )
);

CREATE INDEX ix_member_notifications_inbox
    ON member_notifications(recipient_id, created_at DESC);

CREATE INDEX ix_member_notifications_unread
    ON member_notifications(recipient_id, created_at DESC)
    WHERE read_at IS NULL;
