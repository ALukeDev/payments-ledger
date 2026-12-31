CREATE TABLE reconciliation_boundary (
    only_row boolean PRIMARY KEY DEFAULT true CHECK (only_row),
    entry_id uuid    NOT NULL
);

INSERT INTO reconciliation_boundary (entry_id) VALUES ('00000000-0000-0000-0000-000000000000');

CREATE TABLE reconciliation_checkpoints (
    account_id uuid   PRIMARY KEY REFERENCES accounts (id),
    balance    bigint NOT NULL
);
