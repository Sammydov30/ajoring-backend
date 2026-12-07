-- Milestone 3: accounts and the double-entry ledger (the money core).

-- Member and internal general-ledger (GL) accounts.
CREATE TABLE accounts (
    id          BIGSERIAL PRIMARY KEY,
    account_no  VARCHAR(10) NOT NULL UNIQUE,            -- member accounts: 10-digit NUBAN; GL: 'GLxxxxxxxx'
    member_id   BIGINT REFERENCES members(id),          -- NULL for internal GL accounts
    type        VARCHAR(30) NOT NULL,
    currency    VARCHAR(3)  NOT NULL DEFAULT 'NGN',
    balance     NUMERIC(19,2) NOT NULL DEFAULT 0,
    status      VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    version     BIGINT      NOT NULL DEFAULT 0,          -- optimistic locking
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    -- GL accounts may run negative (they mirror member balances); member accounts may not.
    CONSTRAINT chk_accounts_balance CHECK (type LIKE 'GL\_%' OR balance >= 0),
    CONSTRAINT chk_accounts_type CHECK (type IN (
        'SAVINGS', 'SHARES', 'LOAN',
        'GL_CASH', 'GL_SHARE_CAPITAL', 'GL_INTEREST_INCOME', 'GL_SUSPENSE'
    )),
    CONSTRAINT chk_accounts_status CHECK (status IN ('ACTIVE', 'FROZEN', 'CLOSED'))
);
CREATE INDEX idx_accounts_member ON accounts(member_id);

-- One row per money movement. Every transfer has exactly two ledger entries.
CREATE TABLE transfers (
    id               BIGSERIAL PRIMARY KEY,
    reference        VARCHAR(40) NOT NULL UNIQUE,
    type             VARCHAR(20) NOT NULL,
    from_account_id  BIGINT NOT NULL REFERENCES accounts(id),
    to_account_id    BIGINT NOT NULL REFERENCES accounts(id),
    amount           NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    status           VARCHAR(20) NOT NULL,
    narration        VARCHAR(255),
    initiated_by     BIGINT REFERENCES users(id),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_transfers_accounts_differ CHECK (from_account_id <> to_account_id),
    CONSTRAINT chk_transfers_type CHECK (type IN (
        'DEPOSIT', 'WITHDRAWAL', 'TRANSFER', 'LOAN_DISBURSEMENT', 'REPAYMENT', 'REVERSAL'
    )),
    CONSTRAINT chk_transfers_status CHECK (status IN ('COMPLETED', 'FAILED', 'REVERSED'))
);
CREATE INDEX idx_transfers_from ON transfers(from_account_id, created_at DESC);
CREATE INDEX idx_transfers_to   ON transfers(to_account_id, created_at DESC);

-- Double-entry ledger: IMMUTABLE. Exactly one DEBIT and one CREDIT per transfer,
-- of equal amount, so SUM(debits) = SUM(credits) always holds. Corrections are
-- new reversing entries, never edits or deletes.
CREATE TABLE ledger_entries (
    id             BIGSERIAL PRIMARY KEY,
    transfer_id    BIGINT NOT NULL REFERENCES transfers(id),
    account_id     BIGINT NOT NULL REFERENCES accounts(id),
    direction      VARCHAR(6) NOT NULL CHECK (direction IN ('DEBIT', 'CREDIT')),
    amount         NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    balance_after  NUMERIC(19,2) NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_ledger_account_time ON ledger_entries(account_id, created_at DESC);
CREATE INDEX idx_ledger_transfer     ON ledger_entries(transfer_id);

-- Member account numbers: 9-digit serial from this sequence + 1 NUBAN check digit.
CREATE SEQUENCE account_serial_seq START 1;

-- Internal general-ledger accounts. One per purpose; created once, here.
INSERT INTO accounts (account_no, member_id, type, balance, status) VALUES
    ('GL00000001', NULL, 'GL_CASH',           0, 'ACTIVE'),
    ('GL00000002', NULL, 'GL_SHARE_CAPITAL',  0, 'ACTIVE'),
    ('GL00000003', NULL, 'GL_INTEREST_INCOME',0, 'ACTIVE'),
    ('GL00000004', NULL, 'GL_SUSPENSE',       0, 'ACTIVE');
