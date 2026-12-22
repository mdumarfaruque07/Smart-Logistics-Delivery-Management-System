ALTER TABLE orders ADD COLUMN request_key varchar(128);
CREATE UNIQUE INDEX customer_request_key ON orders(customer_id, request_key)
    WHERE request_key IS NOT NULL;
