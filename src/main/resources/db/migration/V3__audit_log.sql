-- Milestone 2: append-only audit trail. Owned by the `audit` module.
-- A business record of who changed what (not an application log).

CREATE TABLE audit_log (
    id            BIGSERIAL PRIMARY KEY,
    actor_user_id BIGINT,
    action        VARCHAR(60) NOT NULL,
    entity_type   VARCHAR(40) NOT NULL,
    entity_id     BIGINT,
    before_state  JSONB,
    after_state   JSONB,
    ip            VARCHAR(45),
    request_id    VARCHAR(64),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_audit_log_entity ON audit_log(entity_type, entity_id);
CREATE INDEX idx_audit_log_actor ON audit_log(actor_user_id, created_at DESC);
