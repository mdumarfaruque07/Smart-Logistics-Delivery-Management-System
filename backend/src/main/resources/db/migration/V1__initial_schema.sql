CREATE TABLE users (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    email text NOT NULL CHECK (btrim(email) <> ''),
    password_hash text NOT NULL CHECK (btrim(password_hash) <> ''),
    role text NOT NULL CHECK (role IN ('CUSTOMER', 'PARTNER', 'ADMIN'))
);

CREATE UNIQUE INDEX users_email_unique ON users (lower(btrim(email)));

CREATE TABLE warehouses (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name text NOT NULL CHECK (btrim(name) <> ''),
    address text NOT NULL CHECK (btrim(address) <> '')
);

CREATE TABLE products (
    sku text PRIMARY KEY CHECK (btrim(sku) <> ''),
    name text NOT NULL CHECK (btrim(name) <> '')
);

CREATE TABLE inventory (
    warehouse_id bigint NOT NULL REFERENCES warehouses(id),
    sku text NOT NULL REFERENCES products(sku),
    available_quantity integer NOT NULL DEFAULT 0 CHECK (available_quantity >= 0),
    PRIMARY KEY (warehouse_id, sku)
);

CREATE TABLE orders (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id bigint NOT NULL REFERENCES users(id),
    warehouse_id bigint NOT NULL REFERENCES warehouses(id),
    delivery_address text NOT NULL CHECK (btrim(delivery_address) <> ''),
    status text NOT NULL DEFAULT 'PLACED'
        CHECK (status IN ('PLACED', 'ASSIGNED', 'OUT_FOR_DELIVERY', 'DELIVERED', 'CANCELLED')),
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE order_items (
    order_id bigint NOT NULL REFERENCES orders(id),
    sku text NOT NULL REFERENCES products(sku),
    quantity integer NOT NULL CHECK (quantity > 0),
    PRIMARY KEY (order_id, sku)
);
