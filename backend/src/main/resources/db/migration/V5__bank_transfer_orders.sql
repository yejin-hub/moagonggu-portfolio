-- Additive only: legacy orders have no deadline and are never auto-expired.
ALTER TABLE group_buys ADD COLUMN bank_name VARCHAR(80), ADD COLUMN bank_account VARCHAR(64), ADD COLUMN bank_holder VARCHAR(80), ADD COLUMN payment_hours INTEGER;
ALTER TABLE group_buys ADD CONSTRAINT ck_payment_hours CHECK (payment_hours BETWEEN 1 AND 168);
ALTER TABLE orders ADD COLUMN bank_name VARCHAR(80), ADD COLUMN bank_account VARCHAR(64), ADD COLUMN bank_holder VARCHAR(80), ADD COLUMN payment_deadline TIMESTAMPTZ;
ALTER TABLE order_items ADD COLUMN product_name_snapshot VARCHAR(200), ADD COLUMN image_url_snapshot VARCHAR(2048);
CREATE INDEX ix_orders_payment_expiry ON orders(status,payment_deadline);
