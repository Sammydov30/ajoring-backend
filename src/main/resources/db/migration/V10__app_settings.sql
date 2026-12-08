-- Feature: admin-managed runtime settings. A small key/value store the admin
-- edits to steer app behaviour (active payment gateway, withdrawal approval
-- mode, etc.) without a redeploy. Keys are defined in code (SettingKey); this
-- seeds their initial values. The value's meaning/type comes from the enum.

CREATE TABLE app_settings (
    key        VARCHAR(80) PRIMARY KEY,
    value      TEXT        NOT NULL,
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

INSERT INTO app_settings (key, value) VALUES
    ('payments.active_gateway',           'PAYSTACK'),
    ('payments.funding_enabled',          'false'),
    ('withdrawals.approval_required',     'true'),
    ('withdrawals.auto_approve_limit',    '0');
