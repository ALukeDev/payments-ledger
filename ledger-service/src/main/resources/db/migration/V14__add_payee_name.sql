ALTER TABLE transfers ADD COLUMN payee_name text
    CONSTRAINT transfers_payee_name_check CHECK (payee_name IS NULL OR type = 'payment');
