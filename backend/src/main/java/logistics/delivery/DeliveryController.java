package logistics.delivery;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import logistics.delivery.RouteEngine.Position;
import logistics.delivery.RouteEngine.Route;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;

@RestController
@RequestMapping("/api")
class DeliveryController {
    private final JdbcTemplate jdbc;
    private final RouteEngine routes;
    private final ObjectMapper json;

    DeliveryController(JdbcTemplate jdbc, RouteEngine routes, ObjectMapper json) {
        this.jdbc = jdbc;
        this.routes = routes;
        this.json = json;
    }

    @GetMapping("/routes")
    Route route(@RequestParam String from, @RequestParam String to) {
        if (!routes.known(from) || !routes.known(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown road node");
        }
        return routes.find(from, to).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    record Location(String node) {}

    @PutMapping("/partners/me/location")
    @Transactional
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void checkIn(Principal principal, @RequestBody Location location) {
        if (!routes.known(location.node())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown road node");
        }
        Long partner = jdbc.queryForList("""
                INSERT INTO partner_positions (partner_id, node)
                SELECT id, ? FROM users WHERE email = ? AND role = 'PARTNER'
                ON CONFLICT (partner_id) DO UPDATE SET node = excluded.node
                RETURNING partner_id
                """, Long.class, location.node(), principal.getName()).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN));
        // The upsert locks the same position row as dispatch. A busy check-in rolls back.
        if (jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM orders WHERE partner_id = ?
                               AND status IN ('ASSIGNED', 'OUT_FOR_DELIVERY'))
                """, Boolean.class, partner)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Delivery in progress");
        }
    }

    record Tracking(long orderId, String status, String priority, Long partnerId, Instant assignedAt,
                    Instant pickupAt, Instant eta, Trip route, Position position) {}

    @GetMapping("/orders/{id}/tracking")
    Tracking tracking(Principal principal, @PathVariable long id) {
        return jdbc.query("""
                SELECT o.* FROM orders o JOIN users u ON u.email = ?
                WHERE o.id = ? AND (u.id = o.customer_id OR u.id = o.partner_id OR u.role = 'ADMIN')
                """, this::readTrip, principal.getName(), id).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @GetMapping("/partners/me/assignment")
    Tracking assignment(Principal principal) {
        return jdbc.query("""
                SELECT o.* FROM orders o JOIN users u ON u.id = o.partner_id
                WHERE u.email = ? AND o.status IN ('ASSIGNED', 'OUT_FOR_DELIVERY')
                """, this::readTrip, principal.getName()).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private Tracking readTrip(ResultSet row, int index) throws SQLException {
        long id = row.getLong("id");
        String status = row.getString("status");
        String priority = row.getString("priority");
        String route = row.getString("route");
        if (route == null) {
            return new Tracking(id, status, priority, null, null, null, null, null, null);
        }
        try {
            Trip trip = json.readValue(route, Trip.class);
            Instant start = row.getTimestamp("assigned_at").toInstant();
            Instant eta = row.getTimestamp("eta").toInstant();
            return new Tracking(id, status, priority, row.getLong("partner_id"), start,
                    row.getTimestamp("pickup_at").toInstant(), eta, trip, trip.positionAt(start, eta, Instant.now()));
        } catch (JsonProcessingException e) {
            throw new SQLException("Cannot read trip for order " + id, e);
        }
    }
}
