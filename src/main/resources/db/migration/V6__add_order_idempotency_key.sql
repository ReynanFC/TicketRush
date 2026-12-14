ALTER TABLE orders
 ADD COLUMN idempotency_key UUID NOT NULL,
 ADD CONSTRAINT orders_user_idempotency_key_unique UNIQUE(idempotency_key, user_id)