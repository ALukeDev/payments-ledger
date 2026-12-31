ALTER TABLE accounts ADD COLUMN name text;

UPDATE accounts SET name = 'Current account' WHERE user_id IS NOT NULL;

ALTER TABLE accounts ADD CONSTRAINT accounts_name_check
    CHECK ((user_id IS NULL AND name IS NULL) OR (user_id IS NOT NULL AND name IS NOT NULL));
