-- Milestone 6: Admin & reports.
-- The audit viewer lists the most recent records first across all entities, so
-- it needs an index on created_at on its own (the existing indexes lead with
-- entity_type or actor_user_id and do not help an unfiltered recency scan).

CREATE INDEX idx_audit_log_created_at ON audit_log(created_at DESC);
