package logistics;

import logistics.delivery.RouteEngine;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
class DashboardController {
    private final JdbcTemplate jdbc;
    private final RouteEngine routes;

    DashboardController(JdbcTemplate jdbc, RouteEngine routes) {
        this.jdbc = jdbc;
        this.routes = routes;
    }

    @GetMapping("/locations")
    List<String> locations() {
        return routes.nodes();
    }

    @GetMapping("/products")
    List<Map<String, Object>> products() {
        return jdbc.queryForList("""
                SELECT p.sku, p.name, max(i.available_quantity) AS available
                FROM products p JOIN inventory i ON i.sku = p.sku
                GROUP BY p.sku ORDER BY p.name, p.sku
                """);
    }

    @GetMapping("/orders")
    List<Map<String, Object>> orders(Principal principal) {
        return jdbc.queryForList("""
                SELECT o.id, o.status, o.priority, o.delivery_address AS address, o.created_at AS created,
                       string_agg(p.name || ' × ' || i.quantity, ', ' ORDER BY p.sku) AS items
                FROM orders o JOIN users u ON u.id = o.customer_id
                JOIN order_items i ON i.order_id = o.id JOIN products p ON p.sku = i.sku
                WHERE u.email = ? GROUP BY o.id ORDER BY o.created_at DESC, o.id DESC
                """, principal.getName());
    }

    @GetMapping("/admin/inventory")
    List<Map<String, Object>> inventory() {
        return jdbc.queryForList("""
                SELECT w.id, w.name AS warehouse, p.sku, p.name, coalesce(i.available_quantity, 0) AS quantity
                FROM warehouses w CROSS JOIN products p
                LEFT JOIN inventory i ON i.warehouse_id = w.id AND i.sku = p.sku
                ORDER BY w.name, w.id, p.name, p.sku
                """);
    }

    @GetMapping("/admin/analytics")
    Map<String, Object> analytics() {
        var totals = jdbc.queryForMap("""
                SELECT count(*) AS total, count(*) FILTER (WHERE status = 'PLACED') AS pending,
                    count(*) FILTER (WHERE status IN ('ASSIGNED', 'OUT_FOR_DELIVERY')) AS active,
                    count(*) FILTER (WHERE status = 'DELIVERED') AS delivered
                FROM orders
                """);
        var daily = jdbc.queryForList("""
                SELECT to_char(d.day, 'Dy') AS label, count(o.id) AS orders
                FROM generate_series(current_date - 6, current_date, interval '1 day') AS d(day)
                LEFT JOIN orders o ON o.created_at >= d.day AND o.created_at < d.day + interval '1 day'
                GROUP BY d.day ORDER BY d.day
                """);
        return Map.of("totals", totals, "daily", daily);
    }
}
