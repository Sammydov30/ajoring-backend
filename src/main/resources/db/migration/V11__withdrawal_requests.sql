-- Member-initiated withdrawals with an optional approval workflow. A member
-- requests a withdrawal from one of their accounts; depending on the
-- admin-managed settings (withdrawals.approval_required and
-- withdrawals.auto_approve_limit) the request either settles straight through
-- or waits in a PENDING queue for staff to approve or reject. The money itself
-- only ever moves through the ledger (as a WITHDRAWAL transfer); this table
-- owns the request's lifecycle, never a balance.

-- Human-friendly reference: 'WR' + an 8-digit serial from this sequence.
CREATE SEQUENCE withdrawal_no_seq START 1;

CREATE TABLE withdrawal_requests (
    id                 BIGSERIAL PRIMARY KEY,
    request_no         VARCHAR(20)   NOT NULL UNIQUE,
    member_id          BIGINT        NOT NULL REFERENCES members(id),
    account_id         BIGINT        NOT NULL REFERENCES accounts(id),
    amount             NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    narration          VARCHAR(255),
    status             VARCHAR(20)   NOT NULL,
    auto_approved      BOOLEAN       NOT NULL DEFAULT false,
    transfer_reference VARCHAR(40),
    rejection_reason   VARCHAR(500),
    requested_by       BIGINT        NOT NULL REFERENCES users(id),
    decided_by         BIGINT        REFERENCES users(id),
    decided_at         TIMESTAMPTZ,
    version            BIGINT        NOT NULL DEFAULT 0,
    created_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT chk_withdrawal_status CHECK (status IN (
        'PENDING', 'APPROVED', 'REJECTED', 'CANCELLED'
    ))
);

-- The member's own history, newest first.
CREATE INDEX idx_withdrawals_member ON withdrawal_requests(member_id, created_at DESC);
-- The staff approval queue filters by status.
CREATE INDEX idx_withdrawals_status ON withdrawal_requests(status);
