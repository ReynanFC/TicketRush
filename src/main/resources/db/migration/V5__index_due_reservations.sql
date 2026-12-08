-- #36: the expiration sweep looks for PENDING reservations whose expires_at has passed, every few seconds.
-- Without an index that is a full scan of reservations, which only grows (CONFIRMED rows stay forever).
--
-- Partial index: only PENDING rows are in it. A reservation is PENDING for at most 10 minutes, so the index stays
-- a few hundred entries however big the table gets, and a row leaves it on its own when its status changes.
-- expires_at is the key so the sweep (ORDER BY expires_at LIMIT n) walks it in order and stops at the batch size.
CREATE INDEX reservations_pending_expires_at_idx
    ON reservations (expires_at)
    WHERE status = 'PENDING';
