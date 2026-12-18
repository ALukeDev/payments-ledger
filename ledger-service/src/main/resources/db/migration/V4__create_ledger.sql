CREATE TABLE accounts (
    id         uuid        PRIMARY KEY DEFAULT uuidv7(),
    user_id    uuid        REFERENCES users (id),
    type       text        NOT NULL CHECK (type IN ('current', 'test_funding')),
    currency   text        NOT NULL CHECK (currency = 'GBP'),
    balance    bigint,
    created_at timestamptz NOT NULL,
    CHECK ((user_id IS NOT NULL AND balance >= 0) OR (user_id IS NULL AND balance IS NULL))
);

CREATE INDEX accounts_user_id ON accounts (user_id);
CREATE UNIQUE INDEX accounts_system_type ON accounts (type) WHERE user_id IS NULL;

INSERT INTO accounts (type, currency, created_at) VALUES ('test_funding', 'GBP', now());

CREATE TABLE transfers (
    id              uuid        PRIMARY KEY DEFAULT uuidv7(),
    type            text        NOT NULL CHECK (type IN ('test_deposit')),
    from_account_id uuid        NOT NULL REFERENCES accounts (id),
    to_account_id   uuid        NOT NULL REFERENCES accounts (id),
    amount          bigint      NOT NULL CHECK (amount > 0),
    currency        text        NOT NULL CHECK (currency = 'GBP'),
    created_at      timestamptz NOT NULL,
    CHECK (from_account_id <> to_account_id)
);

CREATE TABLE entries (
    id          uuid        PRIMARY KEY DEFAULT uuidv7(),
    transfer_id uuid        NOT NULL REFERENCES transfers (id),
    account_id  uuid        NOT NULL REFERENCES accounts (id),
    amount      bigint      NOT NULL CHECK (amount <> 0),
    created_at  timestamptz NOT NULL
);

CREATE INDEX entries_transfer_id ON entries (transfer_id);
CREATE INDEX entries_account_id_id ON entries (account_id, id);

CREATE FUNCTION reject_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '% rows cannot be changed or deleted', TG_TABLE_NAME;
END;
$$;

CREATE TRIGGER transfers_append_only BEFORE UPDATE OR DELETE ON transfers
    FOR EACH ROW EXECUTE FUNCTION reject_change();
CREATE TRIGGER transfers_no_truncate BEFORE TRUNCATE ON transfers
    FOR EACH STATEMENT EXECUTE FUNCTION reject_change();
CREATE TRIGGER entries_append_only BEFORE UPDATE OR DELETE ON entries
    FOR EACH ROW EXECUTE FUNCTION reject_change();
CREATE TRIGGER entries_no_truncate BEFORE TRUNCATE ON entries
    FOR EACH STATEMENT EXECUTE FUNCTION reject_change();

CREATE FUNCTION assert_transfer_balanced(checked_transfer_id uuid) RETURNS void LANGUAGE plpgsql AS $$
DECLARE
    entry_count bigint;
    entry_sum numeric;
    matching_count bigint;
BEGIN
    SELECT count(e.id),
           coalesce(sum(e.amount), 0),
           count(e.id) FILTER (WHERE (e.account_id = t.from_account_id AND e.amount = -t.amount)
                                  OR (e.account_id = t.to_account_id AND e.amount = t.amount))
    INTO entry_count, entry_sum, matching_count
    FROM transfers t
    LEFT JOIN entries e ON e.transfer_id = t.id
    WHERE t.id = checked_transfer_id;

    IF entry_count <> 2 OR entry_sum <> 0 OR matching_count <> 2 THEN
        RAISE EXCEPTION 'Transfer % must have one debit and one credit of its amount', checked_transfer_id;
    END IF;
END;
$$;

CREATE FUNCTION check_new_transfer() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    PERFORM assert_transfer_balanced(NEW.id);
    RETURN NULL;
END;
$$;

CREATE FUNCTION check_new_entry() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    PERFORM assert_transfer_balanced(NEW.transfer_id);
    RETURN NULL;
END;
$$;

CREATE CONSTRAINT TRIGGER transfers_balanced AFTER INSERT ON transfers
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_new_transfer();
CREATE CONSTRAINT TRIGGER entries_balanced AFTER INSERT ON entries
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_new_entry();
