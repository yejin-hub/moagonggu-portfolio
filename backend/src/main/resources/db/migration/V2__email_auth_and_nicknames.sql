-- Additive migration; existing users, social identities and group buys are preserved.
ALTER TABLE users ADD COLUMN password_hash VARCHAR(100);
ALTER TABLE users ADD COLUMN email_verified_at TIMESTAMPTZ;
ALTER TABLE users ADD COLUMN verification_hash VARCHAR(64);
ALTER TABLE users ADD COLUMN verification_expires_at TIMESTAMPTZ;
ALTER TABLE users ADD COLUMN nickname_configured BOOLEAN NOT NULL DEFAULT FALSE;
CREATE UNIQUE INDEX uk_users_verification_hash ON users(verification_hash) WHERE verification_hash IS NOT NULL;
CREATE UNIQUE INDEX uk_users_email_credentials ON users(lower(email)) WHERE password_hash IS NOT NULL;
