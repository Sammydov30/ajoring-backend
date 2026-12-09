-- Scheduled & recurring broadcasts. A daily job sends those that fall due today
-- (a one-off on its date, an annual one on its month/day) to the chosen
-- audience, mirroring a manual broadcast into each recipient's feed + push.
-- Birthday greetings are driven separately by settings (broadcasts.birthday_*),
-- not rows here, since they target individuals by date of birth.

CREATE TABLE scheduled_broadcasts (
    id            BIGSERIAL PRIMARY KEY,
    title         VARCHAR(160)  NOT NULL,
    body          VARCHAR(2000) NOT NULL,
    category      VARCHAR(20)   NOT NULL,
    audience      VARCHAR(20)   NOT NULL,
    schedule_type VARCHAR(10)   NOT NULL,
    send_on       DATE,                 -- for ONCE
    send_month    INT,                  -- for ANNUAL (1-12)
    send_day      INT,                  -- for ANNUAL (1-31)
    active        BOOLEAN       NOT NULL DEFAULT TRUE,
    last_sent_on  DATE,
    created_by    BIGINT        NOT NULL REFERENCES users(id),
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT chk_sched_broadcast_category CHECK (category IN (
        'SYSTEM', 'ANNOUNCEMENT', 'ACCOUNT', 'TRANSACTION', 'LOAN'
    )),
    CONSTRAINT chk_sched_broadcast_audience CHECK (audience IN ('ALL_MEMBERS', 'ALL_USERS')),
    CONSTRAINT chk_sched_broadcast_type CHECK (schedule_type IN ('ONCE', 'ANNUAL')),
    CONSTRAINT chk_sched_broadcast_shape CHECK (
        (schedule_type = 'ONCE'   AND send_on IS NOT NULL)
     OR (schedule_type = 'ANNUAL' AND send_month BETWEEN 1 AND 12 AND send_day BETWEEN 1 AND 31)
    )
);
CREATE INDEX idx_scheduled_broadcasts_active ON scheduled_broadcasts(active);
