-- Milestone 5: loans - application, maker-checker approval, disbursement and
-- a repayment schedule, all settled through the double-entry ledger.

-- A new general-ledger control account: loans receivable (an asset of the
-- co-op, mirrored negative like the other GL accounts). Widen the account-type
-- check to admit it, then seed the account.
ALTER TABLE accounts DROP CONSTRAINT chk_accounts_type;
ALTER TABLE accounts ADD CONSTRAINT chk_accounts_type CHECK (type IN (
    'SAVINGS', 'SHARES', 'LOAN',
    'GL_CASH', 'GL_SHARE_CAPITAL', 'GL_INTEREST_INCOME', 'GL_LOAN_PRINCIPAL', 'GL_SUSPENSE'
));

INSERT INTO accounts (account_no, member_id, type, balance, status) VALUES
    ('GL00000005', NULL, 'GL_LOAN_PRINCIPAL', 0, 'ACTIVE');

-- Human-friendly loan reference: 'LN' + an 8-digit serial from this sequence.
CREATE SEQUENCE loan_no_seq START 1;

-- One row per loan. The money never lives here - it moves through the ledger -
-- but the loan owns its lifecycle (status), its terms, and its running balances
-- (outstanding principal and interest), which are the authoritative amounts owed.
CREATE TABLE loans (
    id                   BIGSERIAL PRIMARY KEY,
    loan_no              VARCHAR(20) NOT NULL UNIQUE,
    member_id            BIGINT NOT NULL REFERENCES members(id),
    account_id           BIGINT REFERENCES accounts(id),          -- the LOAN account, created at disbursement
    principal            NUMERIC(19,2) NOT NULL CHECK (principal > 0),
    annual_rate_percent  NUMERIC(6,3)  NOT NULL CHECK (annual_rate_percent >= 0),
    term_months          INT           NOT NULL CHECK (term_months BETWEEN 1 AND 600),
    interest_method      VARCHAR(20)   NOT NULL,
    purpose              VARCHAR(255),
    status               VARCHAR(20)   NOT NULL,
    total_interest       NUMERIC(19,2) NOT NULL DEFAULT 0 CHECK (total_interest >= 0),
    outstanding_principal NUMERIC(19,2) NOT NULL DEFAULT 0 CHECK (outstanding_principal >= 0),
    outstanding_interest  NUMERIC(19,2) NOT NULL DEFAULT 0 CHECK (outstanding_interest >= 0),
    rejection_reason     VARCHAR(500),
    applied_by           BIGINT NOT NULL REFERENCES users(id),
    approved_by          BIGINT REFERENCES users(id),
    disbursed_by         BIGINT REFERENCES users(id),
    disbursed_at         TIMESTAMPTZ,
    closed_at            TIMESTAMPTZ,
    version              BIGINT NOT NULL DEFAULT 0,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_loans_status CHECK (status IN (
        'APPLIED', 'APPROVED', 'REJECTED', 'CANCELLED', 'DISBURSED', 'CLOSED'
    )),
    CONSTRAINT chk_loans_interest_method CHECK (interest_method IN ('FLAT'))
);
CREATE INDEX idx_loans_member ON loans(member_id, created_at DESC);
CREATE INDEX idx_loans_status ON loans(status);

-- The repayment schedule: one installment per period, generated at disbursement.
-- Each row carries what is due and what has been paid, split into principal and
-- interest. Allocation is interest-first within an installment, earliest first.
CREATE TABLE loan_installments (
    id              BIGSERIAL PRIMARY KEY,
    loan_id         BIGINT NOT NULL REFERENCES loans(id),
    installment_no  INT NOT NULL,
    due_date        DATE NOT NULL,
    principal_due   NUMERIC(19,2) NOT NULL CHECK (principal_due >= 0),
    interest_due    NUMERIC(19,2) NOT NULL CHECK (interest_due >= 0),
    principal_paid  NUMERIC(19,2) NOT NULL DEFAULT 0 CHECK (principal_paid >= 0),
    interest_paid   NUMERIC(19,2) NOT NULL DEFAULT 0 CHECK (interest_paid >= 0),
    status          VARCHAR(10) NOT NULL DEFAULT 'PENDING',
    paid_at         TIMESTAMPTZ,
    CONSTRAINT uq_loan_installment UNIQUE (loan_id, installment_no),
    CONSTRAINT chk_installment_status CHECK (status IN ('PENDING', 'PARTIAL', 'PAID'))
);
CREATE INDEX idx_installments_loan ON loan_installments(loan_id, installment_no);
