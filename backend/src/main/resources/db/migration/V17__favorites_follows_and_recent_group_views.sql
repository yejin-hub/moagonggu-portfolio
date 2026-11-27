CREATE TABLE group_buy_favorites (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id),
    group_buy_id UUID NOT NULL REFERENCES group_buys(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_group_buy_favorites_user_group UNIQUE (user_id, group_buy_id)
);

CREATE INDEX ix_group_buy_favorites_user_created
    ON group_buy_favorites(user_id, created_at DESC);

CREATE TABLE host_follows (
    id UUID PRIMARY KEY,
    follower_id UUID NOT NULL REFERENCES users(id),
    host_id UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_host_follows_follower_host UNIQUE (follower_id, host_id),
    CONSTRAINT ck_host_follows_not_self CHECK (follower_id <> host_id)
);

CREATE INDEX ix_host_follows_follower_created
    ON host_follows(follower_id, created_at DESC);

CREATE TABLE recent_group_views (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id),
    group_buy_id UUID NOT NULL REFERENCES group_buys(id),
    viewed_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_recent_group_views_user_group UNIQUE (user_id, group_buy_id)
);

CREATE INDEX ix_recent_group_views_user_viewed
    ON recent_group_views(user_id, viewed_at DESC);
