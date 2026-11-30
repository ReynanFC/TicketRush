-- Optimistic lock for the Event aggregate (#18): every save checks and raises this version.
-- Events saved before this migration start at 0.
ALTER TABLE events ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
