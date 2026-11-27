CREATE TABLE transaction_reviews (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES orders(id),
    reviewer_id UUID NOT NULL REFERENCES users(id),
    reviewee_id UUID NOT NULL REFERENCES users(id),
    direction VARCHAR(32) NOT NULL,
    rating SMALLINT NOT NULL,
    content VARCHAR(1000),
    transaction_completed_at TIMESTAMPTZ NOT NULL,
    submission_deadline_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_transaction_reviews_direction CHECK (
        direction IN ('PARTICIPANT_TO_LEADER', 'LEADER_TO_PARTICIPANT')
    ),
    CONSTRAINT ck_transaction_reviews_rating CHECK (rating BETWEEN 1 AND 5),
    CONSTRAINT ck_transaction_reviews_parties CHECK (reviewer_id <> reviewee_id),
    CONSTRAINT ck_transaction_reviews_deadline CHECK (
        submission_deadline_at = transaction_completed_at + INTERVAL '14 days'
    ),
    CONSTRAINT uk_transaction_reviews_order_direction UNIQUE (order_id, direction)
);

CREATE INDEX ix_transaction_reviews_reviewee_created
    ON transaction_reviews(reviewee_id, created_at DESC);

CREATE INDEX ix_transaction_reviews_order
    ON transaction_reviews(order_id);
