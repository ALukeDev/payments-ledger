CREATE INDEX notifications_finished_created_at ON notifications (created_at) WHERE next_attempt_at IS NULL;
