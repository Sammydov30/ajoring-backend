-- Milestone 2.5: notifications (email/SMS) and password reset.

CREATE TABLE password_reset_tokens (
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT      NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    used_at    TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_password_reset_user ON password_reset_tokens(user_id);

-- A record of every notification the system attempted to send.
CREATE TABLE notifications (
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT REFERENCES users(id) ON DELETE SET NULL,
    channel    VARCHAR(10)  NOT NULL,
    recipient  VARCHAR(255) NOT NULL,
    type       VARCHAR(40)  NOT NULL,
    subject    VARCHAR(255),
    status     VARCHAR(10)  NOT NULL,
    error      VARCHAR(500),
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    sent_at    TIMESTAMPTZ,
    CONSTRAINT chk_notifications_channel CHECK (channel IN ('EMAIL', 'SMS')),
    CONSTRAINT chk_notifications_status CHECK (status IN ('SENT', 'FAILED'))
);
CREATE INDEX idx_notifications_user ON notifications(user_id, created_at DESC);
