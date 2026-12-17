CREATE TABLE sessions (
    token_hash     bytea       PRIMARY KEY,
    user_id        uuid        NOT NULL REFERENCES users (id),
    created_at     timestamptz NOT NULL,
    last_active_at timestamptz NOT NULL,
    expires_at     timestamptz NOT NULL
);

CREATE INDEX sessions_user_id ON sessions (user_id);

CREATE TABLE security_events (
    id         uuid        PRIMARY KEY DEFAULT uuidv7(),
    user_id    uuid        REFERENCES users (id),
    type       text        NOT NULL,
    ip_address text        NOT NULL,
    device     text,
    created_at timestamptz NOT NULL
);

CREATE INDEX security_events_user_id_created_at ON security_events (user_id, created_at);

CREATE TABLE login_attempts (
    subject_hash bytea       PRIMARY KEY,
    attempts     integer     NOT NULL,
    window_ends  timestamptz NOT NULL
);
