-- In-app notifications, device push tokens, and admin broadcasts.
--
-- The existing `notifications` table logs outbound EMAIL/SMS delivery attempts;
-- these tables are a different concern: the in-app feed a member sees, the push
-- tokens their devices register, and the broadcasts staff send (downtime
-- notices, birthday wishes, public events) which fan out into the feed + push.

CREATE TABLE user_notifications (
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT       NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    title      VARCHAR(160) NOT NULL,
    body       VARCHAR(2000) NOT NULL,
    category   VARCHAR(20)  NOT NULL,
    read_at    TIMESTAMPTZ,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_user_notifications_category CHECK (category IN (
        'SYSTEM', 'ANNOUNCEMENT', 'ACCOUNT', 'TRANSACTION', 'LOAN'
    ))
);
-- The feed: a user's notifications newest first, and the unread-count lookup.
CREATE INDEX idx_user_notifications_feed ON user_notifications(user_id, created_at DESC);

CREATE TABLE push_tokens (
    id           BIGSERIAL PRIMARY KEY,
    user_id      BIGINT      NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    platform     VARCHAR(10) NOT NULL,
    token        TEXT        NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_seen_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_push_tokens_platform CHECK (platform IN ('EXPO', 'WEB')),
    CONSTRAINT uq_push_token UNIQUE (token)
);
CREATE INDEX idx_push_tokens_user ON push_tokens(user_id);

CREATE TABLE broadcasts (
    id              BIGSERIAL PRIMARY KEY,
    title           VARCHAR(160) NOT NULL,
    body            VARCHAR(2000) NOT NULL,
    category        VARCHAR(20)  NOT NULL,
    audience        VARCHAR(20)  NOT NULL,
    recipient_count INT          NOT NULL DEFAULT 0,
    created_by      BIGINT       NOT NULL REFERENCES users(id),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_broadcasts_category CHECK (category IN (
        'SYSTEM', 'ANNOUNCEMENT', 'ACCOUNT', 'TRANSACTION', 'LOAN'
    )),
    CONSTRAINT chk_broadcasts_audience CHECK (audience IN ('ALL_MEMBERS', 'ALL_USERS'))
);
CREATE INDEX idx_broadcasts_created ON broadcasts(created_at DESC);
