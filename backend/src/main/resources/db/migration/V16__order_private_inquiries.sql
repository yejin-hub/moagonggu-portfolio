CREATE TABLE order_inquiries (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES orders(id),
    question_content VARCHAR(3000) NOT NULL,
    answered_by UUID REFERENCES users(id),
    answer_content VARCHAR(3000),
    answered_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_order_inquiries_question CHECK (length(trim(question_content)) > 0),
    CONSTRAINT ck_order_inquiries_answer CHECK (
        (answered_by IS NULL AND answer_content IS NULL AND answered_at IS NULL)
        OR (answered_by IS NOT NULL AND length(trim(answer_content)) > 0 AND answered_at IS NOT NULL)
    )
);

CREATE INDEX ix_order_inquiries_order_created
    ON order_inquiries(order_id, created_at DESC);

CREATE INDEX ix_order_inquiries_unanswered
    ON order_inquiries(order_id, created_at DESC)
    WHERE answered_at IS NULL;
