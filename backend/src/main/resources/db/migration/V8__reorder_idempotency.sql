-- REVIEW BEFORE DEPLOYMENT: transactional lock, conflict/dependency checks, then replace uniqueness.
LOCK TABLE orders IN ACCESS EXCLUSIVE MODE;
DO $$
DECLARE key_columns SMALLINT[];
BEGIN
    SELECT ARRAY[(SELECT attnum FROM pg_attribute WHERE attrelid='orders'::regclass AND attname='group_buy_id'),
                 (SELECT attnum FROM pg_attribute WHERE attrelid='orders'::regclass AND attname='participant_id')]::SMALLINT[] INTO key_columns;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='orders'::regclass
        AND conname='uk_orders_group_buy_participant' AND contype='u' AND conkey=key_columns) THEN
        RAISE EXCEPTION 'Expected order uniqueness is missing or different; review schema manually';
    END IF;
    IF EXISTS (SELECT 1 FROM pg_constraint WHERE confrelid='orders'::regclass AND contype='f'
        AND cardinality(confkey)=cardinality(key_columns) AND confkey @> key_columns) THEN
        RAISE EXCEPTION 'Dependent foreign keys require a reviewed migration';
    END IF;
    IF EXISTS (SELECT 1 FROM orders WHERE status <> 'CANCELLED' GROUP BY group_buy_id,participant_id HAVING COUNT(*)>1) THEN
        RAISE EXCEPTION 'Active order conflicts detected; no data changed';
    END IF;
END $$;
ALTER TABLE orders ADD COLUMN request_key UUID, ADD COLUMN request_fingerprint VARCHAR(64);
CREATE UNIQUE INDEX uk_orders_active_participant ON orders(group_buy_id,participant_id) WHERE status <> 'CANCELLED';
CREATE UNIQUE INDEX uk_orders_participant_request ON orders(participant_id,request_key) WHERE request_key IS NOT NULL;
ALTER TABLE orders DROP CONSTRAINT uk_orders_group_buy_participant;
CREATE INDEX ix_orders_group_participant_history ON orders(group_buy_id,participant_id,created_at DESC,id DESC);
