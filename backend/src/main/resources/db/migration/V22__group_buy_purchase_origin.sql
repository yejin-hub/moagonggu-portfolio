-- Existing group buys remain unclassified; neither column has a default.
ALTER TABLE group_buys
    ADD COLUMN purchase_type VARCHAR(20),
    ADD COLUMN purchase_country VARCHAR(100),
    ADD CONSTRAINT ck_group_buys_purchase_type
        CHECK (purchase_type IN ('DOMESTIC', 'OVERSEAS'));
