CREATE TABLE outbox (
    id           uuid        PRIMARY KEY DEFAULT uuidv7(),
    event_type   text        NOT NULL,
    message_key  uuid        NOT NULL,
    payload      jsonb       NOT NULL,
    created_at   timestamptz NOT NULL,
    published_at timestamptz
);

CREATE INDEX outbox_unpublished ON outbox (id) WHERE published_at IS NULL;
