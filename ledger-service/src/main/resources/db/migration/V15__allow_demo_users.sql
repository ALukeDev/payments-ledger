ALTER TABLE users ADD COLUMN demo boolean NOT NULL DEFAULT false;

ALTER TABLE users ALTER COLUMN password_hash DROP NOT NULL;

ALTER TABLE users ADD CONSTRAINT users_password_check CHECK (demo = (password_hash IS NULL));
