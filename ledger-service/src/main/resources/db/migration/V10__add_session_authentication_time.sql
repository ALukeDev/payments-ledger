ALTER TABLE sessions ADD COLUMN authenticated_at timestamptz;

UPDATE sessions SET authenticated_at = created_at;

ALTER TABLE sessions ALTER COLUMN authenticated_at SET NOT NULL;
