package logistics.inventory;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
class StockRepository {
    private final JdbcTemplate jdbc;

    StockRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Optional<Integer> findQuantity(long warehouseId, String sku) {
        return jdbc.queryForList("""
                SELECT available_quantity FROM inventory
                WHERE warehouse_id = ? AND sku = ?
                """, Integer.class, warehouseId, sku).stream().findFirst();
    }

    boolean setQuantity(long warehouseId, String sku, int quantity) {
        return jdbc.update("""
                INSERT INTO inventory (warehouse_id, sku, available_quantity)
                SELECT w.id, p.sku, ? FROM warehouses w CROSS JOIN products p
                WHERE w.id = ? AND p.sku = ?
                ON CONFLICT (warehouse_id, sku) DO UPDATE
                SET available_quantity = EXCLUDED.available_quantity
                """, quantity, warehouseId, sku) == 1;
    }
}
