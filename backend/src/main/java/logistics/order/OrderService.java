package logistics.order;

import logistics.inventory.Cart;
import logistics.inventory.StockRepository;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.Objects;
import java.util.HashMap;
import java.util.Optional;

@Service
class OrderService {
    private final JdbcTemplate jdbc;
    private final StockRepository stock;

    OrderService(JdbcTemplate jdbc, StockRepository stock) {
        this.jdbc = jdbc;
        this.stock = stock;
    }

    record PlacedOrder(long orderId, long warehouseId, String status) {}

    @Transactional
    public PlacedOrder place(String email, Checkout checkout, String key) {
        var requested = new Cart(checkout.items()).quantities();
        if (key != null) {
            var previous = replay(email, key, checkout, requested);
            if (previous.isPresent()) {
                return previous.get();
            }
        }
        long warehouseId = stock.reserveWarehouse(requested)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "No warehouse can fill this cart"));
        PlacedOrder order = jdbc.query("""
                INSERT INTO orders (customer_id, warehouse_id, delivery_address, destination_node, priority, request_key)
                SELECT id, ?, ?, ?, ?, ? FROM users WHERE email = ? AND role = 'CUSTOMER'
                RETURNING id, warehouse_id, status
                """, (row, index) -> new PlacedOrder(row.getLong("id"), row.getLong("warehouse_id"),
                        row.getString("status")), warehouseId, checkout.deliveryAddress().strip(),
                        checkout.destinationNode(), checkout.priority().name(), key, email)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN));
        requested.forEach((sku, quantity) -> jdbc.update("""
                INSERT INTO order_items (order_id, sku, quantity) VALUES (?, ?, ?)
                """, order.orderId(), sku, quantity));
        return order;
    }

    @Transactional
    public void cancel(String email, long orderId) {
        // The status check and row lock serialize cancellation with pickup and dispatch.
        var warehouses = jdbc.queryForList("""
                UPDATE orders o SET status = 'CANCELLED', partner_id = NULL, route = NULL,
                    assigned_at = NULL, pickup_at = NULL, eta = NULL
                FROM users u WHERE o.customer_id = u.id AND u.email = ? AND o.id = ?
                  AND (o.status = 'PLACED' OR (o.status = 'ASSIGNED' AND o.pickup_at > clock_timestamp()))
                RETURNING o.warehouse_id
                """, Long.class, email, orderId);
        if (warehouses.isEmpty()) {
            String status = jdbc.queryForList("""
                    SELECT o.status FROM orders o JOIN users u ON o.customer_id = u.id
                    WHERE u.email = ? AND o.id = ?
                    """, String.class, email, orderId).stream().findFirst()
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            if ("CANCELLED".equals(status)) {
                return;
            }
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Pickup has already started");
        }
        stock.restoreOrder(warehouses.get(0), orderId);
    }

    private Optional<PlacedOrder> replay(String email, String key, Checkout checkout, Map<String, Long> requested) {
        // A concurrent retry waits for the first checkout to commit or roll back.
        long customer = jdbc.queryForList("SELECT id FROM users WHERE email = ? AND role = 'CUSTOMER' FOR UPDATE",
                Long.class, email).stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN));
        var previous = jdbc.query("""
                SELECT id, warehouse_id, delivery_address, destination_node, priority
                FROM orders WHERE customer_id = ? AND request_key = ?
                """, (row, index) -> {
            if (!checkout.deliveryAddress().strip().equals(row.getString("delivery_address"))
                    || !Objects.equals(checkout.destinationNode(), row.getString("destination_node"))
                    || !checkout.priority().name().equals(row.getString("priority"))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Checkout details changed");
            }
            return new PlacedOrder(row.getLong("id"), row.getLong("warehouse_id"), "PLACED");
        }, customer, key).stream().findFirst();
        if (previous.isPresent()) {
            Map<String, Long> items = new HashMap<>();
            jdbc.query("SELECT sku, quantity FROM order_items WHERE order_id = ?", row -> {
                items.put(row.getString("sku"), row.getLong("quantity"));
            }, previous.get().orderId());
            if (!items.equals(requested)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Checkout items changed");
            }
        }
        return previous;
    }
}
