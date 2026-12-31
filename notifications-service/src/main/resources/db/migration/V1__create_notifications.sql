CREATE TABLE notifications (
    id           uuid        PRIMARY KEY,
    event_id     uuid        NOT NULL UNIQUE,
    account_id   uuid        NOT NULL,
    transfer_id  uuid        NOT NULL,
    amount       bigint      NOT NULL CHECK (amount > 0),
    currency     text        NOT NULL,
    completed_at timestamptz NOT NULL,
    created_at   timestamptz NOT NULL
);
