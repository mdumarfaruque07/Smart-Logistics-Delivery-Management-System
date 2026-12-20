package logistics.inventory;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.SqlArrayValue;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.Map;

@Repository
public class StockRepository {
    private final JdbcTemplate jdbc;

    StockRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Optional<Long> selectWarehouse(Map<String, Long> requested) {
        return eligibleWarehouses(requested, 1).stream().findFirst();
    }

    private List<Long> eligibleWarehouses(Map<String, Long> requested, int limit) {
        var skus = new SqlArrayValue("text", requested.keySet().toArray());
        var quantities = new SqlArrayValue("bigint", requested.values().toArray());
        return jdbc.queryForList("""
                SELECT i.warehouse_id
                FROM unnest(?::text[], ?::bigint[]) AS item(sku, quantity)
                JOIN inventory i ON i.sku = item.sku AND i.available_quantity >= item.quantity
                GROUP BY i.warehouse_id
                HAVING count(*) = ?
                ORDER BY i.warehouse_id
                LIMIT ?
                """, Long.class, skus, quantities, requested.size(), limit);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Long> reserveWarehouse(Map<String, Long> requested) {
        for (long warehouseId : eligibleWarehouses(requested, Integer.MAX_VALUE)) {
            // Lock in a consistent order and recheck stock after any competing checkout.
            var available = jdbc.queryForList("""
                    SELECT i.sku FROM inventory i
                    JOIN unnest(?::text[], ?::bigint[]) AS item(sku, quantity) ON i.sku = item.sku
                    WHERE i.warehouse_id = ? AND i.available_quantity >= item.quantity
                    ORDER BY i.sku FOR UPDATE OF i
                    """, String.class, new SqlArrayValue("text", requested.keySet().toArray()),
                    new SqlArrayValue("bigint", requested.values().toArray()), warehouseId);
            if (available.size() == requested.size()) {
                requested.forEach((sku, quantity) -> jdbc.update("""
                        UPDATE inventory SET available_quantity = available_quantity - ?
                        WHERE warehouse_id = ? AND sku = ?
                        """, quantity, warehouseId, sku));
                return Optional.of(warehouseId);
            }
        }
        return Optional.empty();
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
