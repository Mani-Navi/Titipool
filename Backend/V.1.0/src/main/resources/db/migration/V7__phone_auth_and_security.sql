-- V7: Phone authentication, 2-step phone verification, hashed OTP codes, and one-time password reset links

-- 1. Extend users table with E.164 phone number, verification status, and global token revocation version
ALTER TABLE users ADD COLUMN IF NOT EXISTS phone_number VARCHAR(20) UNIQUE;
ALTER TABLE users ADD COLUMN IF NOT EXISTS is_phone_verified BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE users ADD COLUMN IF NOT EXISTS token_version INT NOT NULL DEFAULT 0;

-- Index for fast phone lookup
CREATE INDEX IF NOT EXISTS idx_users_phone_number ON users(phone_number) WHERE phone_number IS NOT NULL;

-- 2. Hashed OTP verification table (never stores plaintext OTP codes)
CREATE TABLE IF NOT EXISTS otp_codes (
                                         id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    phone_number VARCHAR(20) NOT NULL,
    code_hash    VARCHAR(128) NOT NULL,
    purpose      VARCHAR(30) NOT NULL CHECK (purpose IN ('LOGIN_REGISTER', 'VERIFY_PHONE', 'CHANGE_PHONE_OLD', 'CHANGE_PHONE_NEW')),
    user_id      UUID REFERENCES users(id) ON DELETE CASCADE,
    attempts     INT NOT NULL DEFAULT 0,
    max_attempts INT NOT NULL DEFAULT 5,
    ip_address   VARCHAR(64),
    expires_at   TIMESTAMP NOT NULL,
    used_at      TIMESTAMP,
    created_at   TIMESTAMP NOT NULL DEFAULT NOW()
    );

CREATE INDEX IF NOT EXISTS idx_otp_codes_phone_purpose ON otp_codes(phone_number, purpose, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_otp_codes_ip_created ON otp_codes(ip_address, created_at DESC);

-- 3. One-time password reset tokens table (stores SHA-256 hash of 256-bit random token)
CREATE TABLE IF NOT EXISTS password_reset_tokens (
                                                     id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id    UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash VARCHAR(128) UNIQUE NOT NULL,
    ip_address VARCHAR(64),
    expires_at TIMESTAMP NOT NULL,
    used_at    TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
    );

CREATE INDEX IF NOT EXISTS idx_password_reset_user ON password_reset_tokens(user_id, created_at DESC);