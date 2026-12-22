package logistics.delivery;

import logistics.delivery.RouteEngine.Position;
import logistics.delivery.RouteEngine.Route;
import logistics.delivery.RouteEngine.Stop;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TripTest {
    @Test
    void positionFollowsRoadLengthsAcrossPickup() {
        Stop start = new Stop("Market", 0, new Position(0, 0));
        Stop warehouse = new Stop("Central", 100, new Position(0, 1));
        Stop end = new Stop("Lake", 300, new Position(3, 1));
        Trip trip = Trip.combine(new Route(100, List.of(start, warehouse)),
                new Route(300, List.of(new Stop("Central", 0, warehouse.position()), end)));
        Instant time = Instant.EPOCH;
        Instant eta = time.plusSeconds(40);
        assertEquals(3, trip.stops().size());
        assertEquals(400, trip.totalMetres());
        Instant pickup = time.plusSeconds(10);
        assertEquals(warehouse.position(), trip.positionAt(time, pickup, eta, pickup));
        assertEquals(new Position(1.5, 1), trip.positionAt(time, pickup, eta, time.plusSeconds(25)));
        assertEquals(end.position(), trip.positionAt(time, pickup, eta, time.plusSeconds(45)));
        assertEquals(warehouse.position(), trip.positionAt(time, time.plusSeconds(2), eta, time.plusSeconds(2)));
    }

    @Test
    void sameNodeTripArrivesImmediately() {
        Stop stop = new Stop("Central", 0, new Position(1, 1));
        Route atDepot = new Route(0, List.of(stop));
        Trip trip = Trip.combine(atDepot, atDepot);
        assertEquals(stop.position(), trip.positionAt(Instant.EPOCH, Instant.EPOCH, Instant.EPOCH, Instant.EPOCH));
    }
}
