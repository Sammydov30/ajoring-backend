-- Milestone 7: hardening. An index to keep GL-account lookups and the
-- group-by-type report aggregates off a full accounts scan as the table grows.
-- (GL lookups are also cached in Redis, but the index keeps the cold path and
-- the member-balance aggregates fast.)

CREATE INDEX idx_accounts_type ON accounts(type);
