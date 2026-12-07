-- Milestone 2: members and KYC. Owned by the `member` module.

-- Human-friendly member numbers: AJO + zero-padded sequence value.
CREATE SEQUENCE member_no_seq START 1000;

CREATE TABLE members (
    id               BIGSERIAL PRIMARY KEY,
    user_id          BIGINT      NOT NULL UNIQUE REFERENCES users(id),
    member_no        VARCHAR(20) NOT NULL UNIQUE,
    first_name       VARCHAR(100) NOT NULL,
    last_name        VARCHAR(100) NOT NULL,
    date_of_birth    DATE,
    address          VARCHAR(255),
    bvn_encrypted    VARCHAR(512),              -- AES-GCM ciphertext (base64); never stored in clear
    bvn_last4        VARCHAR(4),                -- for masked display without decrypting
    kyc_status       VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    rejection_reason VARCHAR(255),
    reviewed_by      BIGINT REFERENCES users(id),
    reviewed_at      TIMESTAMPTZ,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    version          BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT chk_members_kyc_status CHECK (kyc_status IN ('PENDING', 'APPROVED', 'REJECTED')),
    -- maker-checker: a member can never review their own KYC
    CONSTRAINT chk_members_reviewer_not_self CHECK (reviewed_by IS NULL OR reviewed_by <> user_id)
);
CREATE INDEX idx_members_kyc_status ON members(kyc_status);

CREATE TABLE kyc_documents (
    id            BIGSERIAL PRIMARY KEY,
    member_id     BIGINT       NOT NULL REFERENCES members(id) ON DELETE CASCADE,
    type          VARCHAR(30)  NOT NULL,
    storage_key   VARCHAR(255) NOT NULL,
    original_name VARCHAR(255),
    content_type  VARCHAR(100),
    size_bytes    BIGINT       NOT NULL,
    uploaded_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_kyc_type
        CHECK (type IN ('NATIONAL_ID', 'PASSPORT', 'DRIVERS_LICENSE', 'UTILITY_BILL', 'PHOTO'))
);
CREATE INDEX idx_kyc_documents_member ON kyc_documents(member_id);
