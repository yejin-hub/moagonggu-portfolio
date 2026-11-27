CREATE TABLE group_buy_search_events (
    id UUID PRIMARY KEY,
    query_text VARCHAR(200) NOT NULL,
    normalized_query VARCHAR(200) NOT NULL,
    searcher_hash VARCHAR(64) NOT NULL,
    searched_on DATE NOT NULL,
    searched_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_group_buy_search_query CHECK (length(trim(query_text)) > 0),
    CONSTRAINT uk_group_buy_search_daily UNIQUE (searcher_hash, normalized_query, searched_on)
);

CREATE INDEX ix_group_buy_search_events_recent
    ON group_buy_search_events(searched_at DESC, normalized_query);
