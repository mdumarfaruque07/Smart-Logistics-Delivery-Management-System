CREATE TABLE partner_positions (
    partner_id bigint PRIMARY KEY REFERENCES users(id),
    node text NOT NULL CHECK (btrim(node) <> '')
);

ALTER TABLE orders
    ADD COLUMN priority text NOT NULL DEFAULT 'STANDARD' CHECK (priority IN ('STANDARD', 'EXPRESS')),
    ADD COLUMN destination_node text,
    ADD COLUMN partner_id bigint REFERENCES users(id),
    ADD COLUMN assigned_at timestamptz,
    ADD COLUMN pickup_at timestamptz,
    ADD COLUMN eta timestamptz,
    ADD COLUMN route jsonb;

CREATE UNIQUE INDEX one_active_trip_per_partner ON orders(partner_id)
    WHERE status IN ('ASSIGNED', 'OUT_FOR_DELIVERY');
