-- Account funding through a payment gateway (Paystack / Flutterwave / Monnify).
-- A member starts a payment; the gateway hosts checkout; the confirming webhook
-- credits the member's account through the ledger, exactly once. This table
-- owns each attempt's lifecycle. Our own `reference` is sent to the gateway as
-- its transaction reference, so the webhook carries it straight back here.

CREATE TABLE funding_transactions (
    id                 BIGSERIAL PRIMARY KEY,
    reference          VARCHAR(40)   NOT NULL UNIQUE,
    gateway            VARCHAR(20)   NOT NULL,
    gateway_reference  VARCHAR(100),
    member_id          BIGINT        NOT NULL REFERENCES members(id),
    account_id         BIGINT        NOT NULL REFERENCES accounts(id),
    amount             NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    status             VARCHAR(20)   NOT NULL,
    transfer_reference VARCHAR(40),
    paid_at            TIMESTAMPTZ,
    initiated_by       BIGINT        NOT NULL REFERENCES users(id),
    version            BIGINT        NOT NULL DEFAULT 0,
    created_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT chk_funding_gateway CHECK (gateway IN ('PAYSTACK', 'FLUTTERWAVE', 'MONNIFY')),
    CONSTRAINT chk_funding_status CHECK (status IN ('PENDING', 'SUCCESS', 'FAILED'))
);

-- The member's funding history, newest first.
CREATE INDEX idx_funding_member ON funding_transactions(member_id, created_at DESC);
