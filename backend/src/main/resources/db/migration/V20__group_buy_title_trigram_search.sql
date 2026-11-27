-- The public catalog uses lower(title) LIKE '%keyword%' for substring search.
CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE INDEX ix_group_buys_public_title_trgm
    ON group_buys USING GIN (lower(title) gin_trgm_ops)
    WHERE deleted_at IS NULL AND status <> 'CANCELLED';
