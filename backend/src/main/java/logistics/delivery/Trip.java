package logistics.delivery;

import logistics.delivery.RouteEngine.Position;
import logistics.delivery.RouteEngine.Route;
import logistics.delivery.RouteEngine.Stop;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

record Trip(List<Stop> stops, long pickupMetres, long totalMetres) {
    static Trip combine(Route pickup, Route delivery) {
        List<Stop> stops = new ArrayList<>(pickup.stops());
        for (int i = 1; i < delivery.stops().size(); i++) {
            Stop stop = delivery.stops().get(i);
            stops.add(new Stop(stop.node(), pickup.metres() + stop.metres(), stop.position()));
        }
        return new Trip(stops, pickup.metres(), pickup.metres() + delivery.metres());
    }

    Position positionAt(Instant start, Instant pickup, Instant eta, Instant now) {
        if (!now.isBefore(eta)) {
            return stops.get(stops.size() - 1).position();
        }
        if (!now.isAfter(start)) {
            return stops.get(0).position();
        }
        double travelled = now.isBefore(pickup)
                ? pickupMetres * (double) Duration.between(start, now).toNanos() / Duration.between(start, pickup).toNanos()
                : pickupMetres + (totalMetres - pickupMetres) * (double) Duration.between(pickup, now).toNanos()
                        / Duration.between(pickup, eta).toNanos();
        for (int i = 1; i < stops.size(); i++) {
            Stop a = stops.get(i - 1);
            Stop b = stops.get(i);
            if (travelled < b.metres()) {
                double fraction = (travelled - a.metres()) / (b.metres() - a.metres());
                double lat = a.position().latitude() + fraction * (b.position().latitude() - a.position().latitude());
                double lon = a.position().longitude() + fraction * (b.position().longitude() - a.position().longitude());
                return new Position(lat, lon);
            }
        }
        return stops.get(stops.size() - 1).position();
    }
}
