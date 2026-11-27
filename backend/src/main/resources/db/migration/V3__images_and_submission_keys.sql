-- Additive only. Apply separately after backup/review; never rewrites V1/V2 data.
ALTER TABLE group_buys ADD COLUMN cover_image_url VARCHAR(2048);
ALTER TABLE group_buys ADD COLUMN submission_key UUID;
ALTER TABLE group_buys ADD COLUMN submission_hash VARCHAR(64);
CREATE UNIQUE INDEX uk_group_buys_submission ON group_buys(leader_id, submission_key) WHERE submission_key IS NOT NULL;
ALTER TABLE products ADD COLUMN image_url VARCHAR(2048);
CREATE TABLE image_uploads (
    id UUID PRIMARY KEY,
    owner_id UUID NOT NULL REFERENCES users(id),
    object_key VARCHAR(300) NOT NULL UNIQUE,
    public_url VARCHAR(2048) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    attached_group_id UUID REFERENCES group_buys(id)
);
CREATE INDEX ix_image_uploads_pending ON image_uploads(created_at) WHERE attached_group_id IS NULL;
ALTER TABLE image_uploads ENABLE ROW LEVEL SECURITY;
-- Application DB role must have access; no anon/authenticated policies are granted.
