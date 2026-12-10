-- Public reference id for accounts, matching members and loans (V15). The numeric
-- primary key stays the internal identity; the UUID is what user-facing URLs use.
-- gen_random_uuid() (PostgreSQL 13+) also backfills every existing row, GL accounts
-- included, as the column is added.

ALTER TABLE accounts ADD COLUMN public_id UUID NOT NULL DEFAULT gen_random_uuid();
ALTER TABLE accounts ADD CONSTRAINT uq_accounts_public_id UNIQUE (public_id);
