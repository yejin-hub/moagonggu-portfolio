-- Separate order-address capture from the point at which delivery preparation begins.
ALTER TABLE shipments
    ADD COLUMN preparing_at TIMESTAMPTZ,
    ADD COLUMN shipped_at TIMESTAMPTZ,
    ADD COLUMN delivered_at TIMESTAMPTZ;

-- Preserve the progress of shipments managed before explicit timestamps existed.
UPDATE shipments
SET preparing_at = created_at,
    shipped_at = COALESCE(updated_at, created_at)
WHERE status IN ('SHIPPED', 'IN_TRANSIT', 'DELIVERED', 'RETURNED');

UPDATE shipments
SET delivered_at = COALESCE(updated_at, created_at)
WHERE status = 'DELIVERED';

ALTER TABLE shipments
    ADD CONSTRAINT ck_shipments_delivery_timestamps
    CHECK (
        (shipped_at IS NULL OR preparing_at IS NOT NULL)
        AND (delivered_at IS NULL OR shipped_at IS NOT NULL)
    );

CREATE INDEX ix_shipments_status_preparing_at ON shipments(status, preparing_at);
