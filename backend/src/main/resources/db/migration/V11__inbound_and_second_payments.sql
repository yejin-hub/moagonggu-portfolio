ALTER TABLE shipments
    ALTER COLUMN recipient_name DROP NOT NULL,
    ALTER COLUMN recipient_phone DROP NOT NULL,
    ALTER COLUMN postal_code DROP NOT NULL,
    ALTER COLUMN address_line1 DROP NOT NULL,
    ADD COLUMN delivery_method VARCHAR(20),
    ADD COLUMN store_name VARCHAR(120),
    ADD COLUMN store_address VARCHAR(255),
    ADD COLUMN store_id VARCHAR(100);

ALTER TABLE shipments
    ADD CONSTRAINT ck_shipments_delivery_method
        CHECK (delivery_method IS NULL OR delivery_method IN ('HOME', 'CU_HALF', 'GS_HALF')),
    ADD CONSTRAINT ck_shipments_delivery_destination CHECK (
        (delivery_method IS NULL AND store_name IS NULL AND store_address IS NULL AND store_id IS NULL)
        OR (delivery_method = 'HOME' AND postal_code IS NOT NULL AND address_line1 IS NOT NULL
            AND store_name IS NULL AND store_address IS NULL AND store_id IS NULL)
        OR (delivery_method IN ('CU_HALF', 'GS_HALF') AND store_name IS NOT NULL AND store_address IS NOT NULL
            AND postal_code IS NULL AND address_line1 IS NULL AND address_line2 IS NULL)
    );

CREATE TABLE group_buy_logistics (
    group_buy_id UUID PRIMARY KEY REFERENCES group_buys(id),
    status VARCHAR(30) NOT NULL CHECK (status IN ('NOT_STARTED', 'EXTERNAL_ORDERED', 'INTERNATIONAL_SHIPPING', 'ARRIVED')),
    arrived_at TIMESTAMPTZ,
    arrived_by UUID REFERENCES users(id),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_group_buy_logistics_arrival CHECK (
        (status = 'ARRIVED' AND arrived_at IS NOT NULL AND arrived_by IS NOT NULL)
        OR (status <> 'ARRIVED' AND arrived_at IS NULL AND arrived_by IS NULL)
    )
);

CREATE TABLE second_payment_batches (
    id UUID PRIMARY KEY,
    group_buy_id UUID NOT NULL REFERENCES group_buys(id),
    international_total BIGINT NOT NULL CHECK (international_total >= 0),
    participant_count INTEGER NOT NULL CHECK (participant_count > 0),
    allocation_method VARCHAR(24) NOT NULL CHECK (allocation_method IN ('EQUAL', 'QUANTITY_WEIGHTED', 'MANUAL')),
    bank_name VARCHAR(80) NOT NULL,
    bank_account VARCHAR(64) NOT NULL,
    bank_holder VARCHAR(80) NOT NULL,
    payment_deadline TIMESTAMPTZ NOT NULL,
    current_batch BOOLEAN NOT NULL DEFAULT TRUE,
    correction_reason VARCHAR(500),
    supersedes_id UUID REFERENCES second_payment_batches(id),
    created_by UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_second_payment_batch_correction CHECK (
        (supersedes_id IS NULL AND correction_reason IS NULL)
        OR (supersedes_id IS NOT NULL AND correction_reason IS NOT NULL AND length(trim(correction_reason)) > 0)
    )
);
CREATE UNIQUE INDEX uk_second_payment_batches_current ON second_payment_batches(group_buy_id) WHERE current_batch;
CREATE INDEX ix_second_payment_batches_group_created ON second_payment_batches(group_buy_id, created_at DESC);

CREATE TABLE second_payments (
    id UUID PRIMARY KEY,
    batch_id UUID NOT NULL REFERENCES second_payment_batches(id),
    order_id UUID NOT NULL REFERENCES orders(id),
    participant_id UUID NOT NULL REFERENCES users(id),
    international_share BIGINT NOT NULL CHECK (international_share >= 0),
    domestic_fee BIGINT NOT NULL CHECK (domestic_fee >= 0),
    additional_fee BIGINT NOT NULL CHECK (additional_fee >= 0),
    total_amount BIGINT NOT NULL CHECK (total_amount = international_share + domestic_fee + additional_fee),
    status VARCHAR(20) NOT NULL CHECK (status IN ('PENDING', 'CONFIRMED', 'NO_PAYMENT')),
    confirmed_at TIMESTAMPTZ,
    confirmed_by UUID REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_second_payments_batch_order UNIQUE (batch_id, order_id),
    CONSTRAINT ck_second_payment_confirmed CHECK (
        (status = 'CONFIRMED' AND confirmed_at IS NOT NULL AND confirmed_by IS NOT NULL)
        OR (status <> 'CONFIRMED' AND confirmed_at IS NULL AND confirmed_by IS NULL)
    ),
    CONSTRAINT ck_second_payment_zero CHECK (
        (total_amount = 0 AND status = 'NO_PAYMENT')
        OR (total_amount > 0 AND status IN ('PENDING', 'CONFIRMED'))
    )
);
CREATE INDEX ix_second_payments_order_batch ON second_payments(order_id, created_at DESC);
CREATE INDEX ix_second_payments_batch_status ON second_payments(batch_id, status);

CREATE TABLE second_payment_adjustments (
    id UUID PRIMARY KEY,
    second_payment_id UUID NOT NULL REFERENCES second_payments(id),
    label VARCHAR(100) NOT NULL,
    amount BIGINT NOT NULL CHECK (amount >= 0),
    description VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX ix_second_payment_adjustments_payment ON second_payment_adjustments(second_payment_id);
