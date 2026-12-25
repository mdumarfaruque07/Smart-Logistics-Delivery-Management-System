package logistics.delivery;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
public class RouteEngine {
    public record Position(double latitude, double longitude) {}
    public record Stop(String node, long metres, Position position) {}
    public record Route(long metres, List<Stop> stops) {}

    private final Map<String, Position> locations = new HashMap<>();
    private final Path executable;
    private final Path roads;
    private final RouteCache cache;
    private final String keyPrefix;

    RouteEngine(@Value("${routing.root:}") String root, RouteCache cache) throws IOException {
        Path project = root.isBlank() && Files.isDirectory(Path.of("../route-engine")) ? Path.of("..") : Path.of(root);
        executable = project.resolve("out/route.exe").toAbsolutePath().normalize();
        roads = project.resolve("route-engine/data/roads.txt");
        this.cache = cache;
        keyPrefix = "parcelway:route:v1:" + UUID.nameUUIDFromBytes(Files.readAllBytes(roads)) + ":";
        for (String line : Files.readAllLines(roads.resolveSibling("locations.csv"))) {
            String[] fields = line.split(",");
            locations.put(fields[0], new Position(Double.parseDouble(fields[1]), Double.parseDouble(fields[2])));
        }
    }

    public boolean known(String node) {
        return locations.containsKey(node);
    }

    public List<String> nodes() {
        return locations.keySet().stream().sorted().toList();
    }

    Optional<Route> find(String from, String to) {
        if (!known(from) || !known(to)) {
            return Optional.empty();
        }
        String key = keyPrefix + from + ":" + to;
        String cached = cache.get(key);
        if (cached != null) {
            try {
                return Optional.of(parse(cached, from, to));
            } catch (IOException | NumberFormatException invalid) {
                // Replace malformed cache entries with fresh engine output.
            }
        }
        try {
            Process process = new ProcessBuilder(executable.toString(), roads.toString(), from, to, "--steps")
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            try (var output = process.inputReader()) {
                if (!process.waitFor(5, TimeUnit.SECONDS)) {
                    throw new IOException("Route calculation timed out");
                }
                if (process.exitValue() == 2) {
                    return Optional.empty();
                }
                if (process.exitValue() != 0) {
                    throw new IOException("Route engine exited with code " + process.exitValue());
                }
                String steps = String.join("\n", output.lines().toList());
                Route route = parse(steps, from, to);
                cache.put(key, steps);
                return Optional.of(route);
            } finally {
                process.destroyForcibly();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Routing interrupted", e);
        } catch (IOException | NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Routing unavailable", e);
        }
    }

    private Route parse(String steps, String from, String to) throws IOException {
        List<Stop> stops = new ArrayList<>();
        long distance = 0;
        for (String line : steps.lines().toList()) {
            String[] step = line.split(" ");
            if (step.length != 2 || !known(step[1])) {
                throw new IOException("Invalid route step");
            }
            long metres = Long.parseLong(step[0]);
            if (metres < distance || (stops.isEmpty() && metres != 0)) {
                throw new IOException("Invalid route distance");
            }
            distance = metres;
            stops.add(new Stop(step[1], distance, locations.get(step[1])));
        }
        if (stops.isEmpty() || !stops.get(0).node().equals(from) || !stops.get(stops.size()-1).node().equals(to)) {
            throw new IOException("Incomplete route");
        }
        return new Route(distance, stops);
    }
}
