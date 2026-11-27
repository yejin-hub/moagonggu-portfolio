CREATE TABLE group_buy_announcements (
    id UUID PRIMARY KEY,
    group_buy_id UUID NOT NULL REFERENCES group_buys(id),
    author_id UUID NOT NULL REFERENCES users(id),
    title VARCHAR(100) NOT NULL,
    content VARCHAR(3000) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_group_buy_announcements_title CHECK (length(trim(title)) > 0),
    CONSTRAINT ck_group_buy_announcements_content CHECK (length(trim(content)) > 0)
);

CREATE INDEX ix_group_buy_announcements_group_created
    ON group_buy_announcements(group_buy_id, created_at DESC);
