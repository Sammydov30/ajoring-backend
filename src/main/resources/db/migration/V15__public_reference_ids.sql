-- Public reference ids. Members and loans get a stable, non-enumerable UUID to
-- show and share (URLs, references, support), while the numeric primary key stays
-- the internal identity and all foreign keys are unchanged. gen_random_uuid() is
-- built into PostgreSQL 13+, so no extension is needed; the DEFAULT also backfills
-- every existing row as the column is added.

ALTER TABLE members ADD COLUMN public_id UUID NOT NULL DEFAULT gen_random_uuid();
ALTER TABLE loans   ADD COLUMN public_id UUID NOT NULL DEFAULT gen_random_uuid();

ALTER TABLE members ADD CONSTRAINT uq_members_public_id UNIQUE (public_id);
ALTER TABLE loans   ADD CONSTRAINT uq_loans_public_id   UNIQUE (public_id);
