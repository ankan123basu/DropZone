-- "My orders" is also what every buyer asks for, again and again, while waiting for a new order to appear. Without this
-- index each of these requests read the whole table, which slowed the creation of the orders they were waiting for.
CREATE INDEX idx_orders_user_id_created_at ON orders (user_id, created_at DESC);
