package logistics.order;

import logistics.inventory.Cart;
import logistics.inventory.StockRepository;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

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
    public PlacedOrder place(String email, Checkout checkout) {
        var requested = new Cart(checkout.items()).quantities();
        long warehouseId = stock.reserveWarehouse(requested)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "No warehouse can fill this cart"));
        PlacedOrder order = jdbc.query("""
                INSERT INTO orders (customer_id, warehouse_id, delivery_address, destination_node, priority)
                SELECT id, ?, ?, ?, ? FROM users WHERE email = ? AND role = 'CUSTOMER'
                RETURNING id, warehouse_id, status
                """, (row, index) -> new PlacedOrder(row.getLong("id"), row.getLong("warehouse_id"),
                        row.getString("status")), warehouseId, checkout.deliveryAddress().strip(),
                        checkout.destinationNode(), checkout.priority().name(), email)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN));
        requested.forEach((sku, quantity) -> jdbc.update("""
                INSERT INTO order_items (order_id, sku, quantity) VALUES (?, ?, ?)
                """, order.orderId(), sku, quantity));
        return order;
    }
}
