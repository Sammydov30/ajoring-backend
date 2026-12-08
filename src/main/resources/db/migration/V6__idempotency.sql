-- Milestone 4: idempotency keys for money-moving requests.
--
-- A client may send an Idempotency-Key header on a deposit, withdrawal or
-- transfer. The first request with a given (user, key) runs and its response is
-- stored here; any later request with the same key returns the stored response
-- instead of moving money again. The UNIQUE constraint is what guarantees a key
-- can commit exactly once - a concurrent duplicate fails and its transfer rolls
-- back with it (the record and the ledger write share one transaction).

CREATE TABLE idempotency_keys (
    id             BIGSERIAL PRIMARY KEY,
    user_id        BIGINT      NOT NULL REFERENCES users(id),
    idem_key       VARCHAR(120) NOT NULL,
    scope          VARCHAR(60) NOT NULL,                 -- endpoint identity, e.g. 'transfer:42'
    fingerprint    VARCHAR(64) NOT NULL,                 -- SHA-256 hex of scope + request body
    response_status SMALLINT   NOT NULL,
    response_body  JSONB       NOT NULL,                 -- the cached success response
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_idempotency_user_key UNIQUE (user_id, idem_key)
);

CREATE INDEX idx_idempotency_created_at ON idempotency_keys (created_at);
