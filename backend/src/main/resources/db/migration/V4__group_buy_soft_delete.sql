ALTER TABLE group_buys ADD COLUMN deleted_at TIMESTAMPTZ;

CREATE INDEX ix_group_buys_active_status_recruitment_ends_at
    ON group_buys(status, recruitment_ends_at)
    WHERE deleted_at IS NULL;
