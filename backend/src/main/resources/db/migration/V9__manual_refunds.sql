-- Accounts are AES-GCM ciphertext only. No plaintext financial account columns.
CREATE TABLE refund_requests (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL UNIQUE REFERENCES orders(id),
    status VARCHAR(20) NOT NULL CHECK(status IN ('REQUESTED','REVIEWING','COMPLETED','REJECTED')),
    late_payment BOOLEAN NOT NULL,
    requested_amount NUMERIC(12,2) NOT NULL CHECK(requested_amount>0),
    verified_received_amount NUMERIC(12,2),
    reason VARCHAR(500) NOT NULL,
    account_ciphertext TEXT,
    account_key_id VARCHAR(80),
    receipt_verified_at TIMESTAMPTZ,
    receipt_verified_by UUID REFERENCES users(id),
    processed_at TIMESTAMPTZ,
    processed_by UUID REFERENCES users(id),
    decision_reason VARCHAR(500),
    transfer_acknowledged BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_refund_verified_amount CHECK(verified_received_amount>0 AND verified_received_amount<=requested_amount),
    CONSTRAINT ck_refund_completion CHECK(status<>'COMPLETED' OR
        (receipt_verified_at IS NOT NULL AND receipt_verified_by IS NOT NULL AND verified_received_amount IS NOT NULL
        AND transfer_acknowledged AND processed_at IS NOT NULL AND processed_by IS NOT NULL))
);
CREATE INDEX ix_refund_requests_status_created ON refund_requests(status,created_at);
-- Spring's dedicated backend role must be the owner/BYPASSRLS role; no browser grants.
ALTER TABLE refund_requests ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON refund_requests FROM PUBLIC;
DO $$
DECLARE browser_role TEXT;
BEGIN
    FOREACH browser_role IN ARRAY ARRAY['anon','authenticated'] LOOP
        IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname=browser_role) THEN
            EXECUTE format('REVOKE ALL ON TABLE refund_requests FROM %I',browser_role);
        END IF;
    END LOOP;
END $$;
