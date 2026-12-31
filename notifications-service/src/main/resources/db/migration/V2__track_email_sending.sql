ALTER TABLE notifications
    ADD COLUMN sent_at         timestamptz,
    ADD COLUMN next_attempt_at timestamptz,
    ADD COLUMN attempts        integer NOT NULL DEFAULT 0;

CREATE INDEX notifications_next_attempt_at ON notifications (next_attempt_at) WHERE next_attempt_at IS NOT NULL;
