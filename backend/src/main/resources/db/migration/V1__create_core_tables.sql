CREATE TABLE users (
    id UUID PRIMARY KEY,
    email VARCHAR(320) UNIQUE,
    display_name VARCHAR(80) NOT NULL,
    avatar_url VARCHAR(2048),
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_users_status CHECK (status IN ('PENDING', 'ACTIVE', 'SUSPENDED', 'DELETED'))
);

CREATE TABLE social_accounts (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id),
    provider VARCHAR(20) NOT NULL,
    provider_user_id VARCHAR(255) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_social_accounts_provider CHECK (provider IN ('KAKAO', 'NAVER')),
    CONSTRAINT uk_social_accounts_provider_user UNIQUE (provider, provider_user_id),
    CONSTRAINT uk_social_accounts_user_provider UNIQUE (user_id, provider)
);

CREATE INDEX ix_social_accounts_user_id ON social_accounts(user_id);

CREATE TABLE group_buys (
    id UUID PRIMARY KEY,
    title VARCHAR(200) NOT NULL,
    description TEXT,
    leader_id UUID NOT NULL REFERENCES users(id),
    status VARCHAR(20) NOT NULL,
    recruitment_starts_at TIMESTAMPTZ NOT NULL,
    recruitment_ends_at TIMESTAMPTZ NOT NULL,
    type VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_group_buys_status CHECK (status IN ('RECRUITING', 'FULL', 'CLOSED', 'CANCELLED')),
    CONSTRAINT ck_group_buys_type CHECK (type IN ('SLOT', 'ORDER')),
    CONSTRAINT ck_group_buys_recruitment_period CHECK (recruitment_ends_at > recruitment_starts_at)
);

CREATE INDEX ix_group_buys_leader_id ON group_buys(leader_id);
CREATE INDEX ix_group_buys_status_recruitment_ends_at ON group_buys(status, recruitment_ends_at);

CREATE TABLE products (
    id UUID PRIMARY KEY,
    group_buy_id UUID NOT NULL REFERENCES group_buys(id),
    name VARCHAR(200) NOT NULL,
    description TEXT,
    unit_price NUMERIC(12, 2) NOT NULL,
    stock_quantity INTEGER NOT NULL,
    reserved_quantity INTEGER NOT NULL DEFAULT 0,
    slot_code VARCHAR(80),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_products_unit_price CHECK (unit_price >= 0),
    CONSTRAINT ck_products_stock_quantity CHECK (stock_quantity > 0),
    CONSTRAINT ck_products_reserved_quantity CHECK (
        reserved_quantity >= 0 AND reserved_quantity <= stock_quantity
    ),
    CONSTRAINT ck_products_slot_quantity CHECK (slot_code IS NULL OR stock_quantity = 1),
    CONSTRAINT uk_products_group_buy_slot UNIQUE (group_buy_id, slot_code)
);

CREATE INDEX ix_products_group_buy_id ON products(group_buy_id);

CREATE TABLE orders (
    id UUID PRIMARY KEY,
    group_buy_id UUID NOT NULL REFERENCES group_buys(id),
    participant_id UUID NOT NULL REFERENCES users(id),
    status VARCHAR(20) NOT NULL,
    total_amount NUMERIC(12, 2) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_orders_status CHECK (status IN ('PENDING', 'CONFIRMED', 'CANCELLED', 'COMPLETED')),
    CONSTRAINT ck_orders_total_amount CHECK (total_amount >= 0),
    CONSTRAINT uk_orders_group_buy_participant UNIQUE (group_buy_id, participant_id)
);

CREATE INDEX ix_orders_participant_id ON orders(participant_id);

CREATE TABLE order_items (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES orders(id),
    product_id UUID NOT NULL REFERENCES products(id),
    quantity INTEGER NOT NULL,
    unit_price NUMERIC(12, 2) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_order_items_quantity CHECK (quantity > 0),
    CONSTRAINT ck_order_items_unit_price CHECK (unit_price >= 0),
    CONSTRAINT uk_order_items_order_product UNIQUE (order_id, product_id)
);

CREATE INDEX ix_order_items_product_id ON order_items(product_id);

CREATE TABLE settlements (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL UNIQUE REFERENCES orders(id),
    first_amount NUMERIC(12, 2) NOT NULL DEFAULT 0,
    first_paid_amount NUMERIC(12, 2) NOT NULL DEFAULT 0,
    second_amount NUMERIC(12, 2) NOT NULL DEFAULT 0,
    second_paid_amount NUMERIC(12, 2) NOT NULL DEFAULT 0,
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_settlements_amounts CHECK (
        first_amount >= 0
        AND first_paid_amount >= 0 AND first_paid_amount <= first_amount
        AND second_amount >= 0 AND second_paid_amount >= 0 AND second_paid_amount <= second_amount
    ),
    CONSTRAINT ck_settlements_status CHECK (
        status IN ('UNPAID', 'PARTIALLY_PAID', 'PAID', 'OVERDUE', 'CANCELLED')
    )
);

CREATE INDEX ix_settlements_status ON settlements(status);

CREATE TABLE shipments (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL UNIQUE REFERENCES orders(id),
    recipient_name VARCHAR(80) NOT NULL,
    recipient_phone VARCHAR(32) NOT NULL,
    postal_code VARCHAR(20) NOT NULL,
    address_line1 VARCHAR(255) NOT NULL,
    address_line2 VARCHAR(255),
    carrier VARCHAR(80),
    tracking_number VARCHAR(100),
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_shipments_status CHECK (
        status IN ('PREPARING', 'SHIPPED', 'IN_TRANSIT', 'DELIVERED', 'RETURNED', 'CANCELLED')
    ),
    CONSTRAINT ck_shipments_tracking_details CHECK (
        tracking_number IS NULL OR (carrier IS NOT NULL AND length(trim(tracking_number)) > 0)
    ),
    CONSTRAINT uk_shipments_carrier_tracking UNIQUE (carrier, tracking_number)
);

CREATE INDEX ix_shipments_status ON shipments(status);
