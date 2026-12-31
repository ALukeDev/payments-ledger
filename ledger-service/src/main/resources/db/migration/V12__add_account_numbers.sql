ALTER TABLE accounts ADD COLUMN sort_code text, ADD COLUMN account_number text;

CREATE UNIQUE INDEX accounts_sort_code_account_number ON accounts (sort_code, account_number);

DO $$
DECLARE
    account record;
    candidate text;
BEGIN
    FOR account IN SELECT id FROM accounts WHERE user_id IS NOT NULL LOOP
        LOOP
            candidate := lpad(floor(random() * 100000000)::bigint::text, 8, '0');
            EXIT WHEN NOT EXISTS (
                SELECT 1 FROM accounts WHERE sort_code = '999999' AND account_number = candidate
            );
        END LOOP;
        UPDATE accounts SET sort_code = '999999', account_number = candidate WHERE id = account.id;
    END LOOP;
END;
$$;

ALTER TABLE accounts ADD CONSTRAINT accounts_number_check CHECK (
    (user_id IS NULL AND sort_code IS NULL AND account_number IS NULL)
    OR (user_id IS NOT NULL AND sort_code IS NOT NULL AND account_number IS NOT NULL
        AND sort_code ~ '^[0-9]{6}$' AND account_number ~ '^[0-9]{8}$')
);
