package logistics.delivery;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import logistics.delivery.RouteEngine.Route;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

@Service
@EnableScheduling
@ConditionalOnProperty(name = "dispatch.enabled", matchIfMissing = true)
class DispatchService {
    private static final Logger log = LoggerFactory.getLogger(DispatchService.class);
    private final JdbcTemplate jdbc;
    private final RouteEngine routes;
    private final ObjectMapper json;
    private final int speed;

    DispatchService(JdbcTemplate jdbc, RouteEngine routes, ObjectMapper json,
                    @Value("${dispatch.metres-per-second:10}") int speed) {
        if (speed <= 0) {
            throw new IllegalArgumentException("Dispatch speed must be positive");
        }
        this.jdbc = jdbc;
        this.routes = routes;
        this.json = json;
        this.speed = speed;
    }

    record Pending(long id, boolean express, Instant created, String warehouse, String destination) {}
    record Partner(long id, String node) {}
    record Pickup(Partner partner, Route route) {}

    @Scheduled(fixedDelayString = "${dispatch.interval-ms:3000}")
    @Transactional
    public void dispatch() {
        // A single dispatcher owns this queue until its transaction commits.
        if (!jdbc.queryForObject("SELECT pg_try_advisory_xact_lock(21431, 1)", Boolean.class)) {
            return;
        }
        advanceTrips();
        List<Partner> available = jdbc.query("""
                SELECT p.partner_id, p.node FROM partner_positions p
                JOIN users u ON u.id = p.partner_id AND u.role = 'PARTNER'
                WHERE NOT EXISTS (SELECT 1 FROM orders o WHERE o.partner_id = p.partner_id
                                  AND o.status IN ('ASSIGNED', 'OUT_FOR_DELIVERY'))
                ORDER BY p.partner_id FOR UPDATE OF p
                """, (row, index) -> new Partner(row.getLong(1), row.getString(2)));
        if (available.isEmpty()) {
            return;
        }
        PriorityQueue<Pending> queue = new PriorityQueue<>(Comparator.comparing(Pending::express).reversed()
                .thenComparing(Pending::created).thenComparingLong(Pending::id));
        queue.addAll(jdbc.query("""
                SELECT o.id, o.priority = 'EXPRESS', o.created_at, w.name,
                       coalesce(o.destination_node, o.delivery_address)
                FROM orders o JOIN warehouses w ON w.id = o.warehouse_id
                WHERE o.status = 'PLACED'
                """, (row, index) -> new Pending(row.getLong(1), row.getBoolean(2),
                row.getTimestamp(3).toInstant(), row.getString(4), row.getString(5))));

        while (!queue.isEmpty() && !available.isEmpty()) {
            Pending order = queue.remove();
            try {
                var delivery = routes.find(order.warehouse(), order.destination());
                if (delivery.isEmpty()) {
                    continue;
                }
                Pickup pickup = nearest(available, order.warehouse());
                if (pickup != null && assign(order.id(), pickup, delivery.get())) {
                    available.remove(pickup.partner());
                }
            } catch (ResponseStatusException unavailable) {
                log.warn("Routing unavailable for order {}. Dispatch will retry.", order.id(), unavailable.getCause());
                return;
            }
        }
    }

    private Pickup nearest(List<Partner> available, String warehouse) {
        Pickup best = null;
        for (Partner partner : available) {
            var route = routes.find(partner.node(), warehouse);
            if (route.isPresent() && (best == null || route.get().metres() < best.route().metres())) {
                best = new Pickup(partner, route.get());
            }
        }
        return best;
    }

    private boolean assign(long orderId, Pickup pickup, Route delivery) {
        Trip trip = Trip.combine(pickup.route(), delivery);
        try {
            return jdbc.update("""
                    UPDATE orders SET partner_id = ?, status = 'ASSIGNED', assigned_at = statement_timestamp(),
                        pickup_at = statement_timestamp() + ? * interval '1 second',
                        eta = statement_timestamp() + ? * interval '1 second', route = ?::jsonb
                    WHERE id = ? AND status = 'PLACED'
                    """, pickup.partner().id(), (double) trip.pickupMetres() / speed,
                    (double) trip.totalMetres() / speed, json.writeValueAsString(trip), orderId) == 1;
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot store trip", e);
        }
    }

    private void advanceTrips() {
        jdbc.update("""
                WITH completed AS (
                    UPDATE orders SET status = 'DELIVERED'
                    WHERE status IN ('ASSIGNED', 'OUT_FOR_DELIVERY') AND eta <= now()
                    RETURNING partner_id, coalesce(destination_node, delivery_address) AS destination
                )
                UPDATE partner_positions p SET node = c.destination
                FROM completed c WHERE c.partner_id = p.partner_id
                """);
        jdbc.update("""
                UPDATE orders SET status = 'OUT_FOR_DELIVERY'
                WHERE status = 'ASSIGNED' AND pickup_at <= now()
                """);
    }
}
