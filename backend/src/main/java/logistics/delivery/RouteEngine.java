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
import java.util.concurrent.TimeUnit;

@Service
public class RouteEngine {
    public record Position(double latitude, double longitude) {}
    public record Stop(String node, long metres, Position position) {}
    public record Route(long metres, List<Stop> stops) {}

    private final Map<String, Position> locations = new HashMap<>();
    private final Path executable;
    private final Path roads;

    RouteEngine(@Value("${routing.root:}") String root) throws IOException {
        Path project = root.isBlank() && Files.isDirectory(Path.of("../route-engine")) ? Path.of("..") : Path.of(root);
        executable = project.resolve("out/route.exe").toAbsolutePath().normalize();
        roads = project.resolve("route-engine/data/roads.txt");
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
                List<Stop> stops = new ArrayList<>();
                String line;
                while ((line = output.readLine()) != null) {
                    String[] step = line.split(" ");
                    if (step.length != 2 || !known(step[1])) {
                        throw new IOException("Invalid route step");
                    }
                    stops.add(new Stop(step[1], Long.parseLong(step[0]), locations.get(step[1])));
                }
                if (stops.isEmpty() || !stops.get(0).node().equals(from) || !stops.get(stops.size()-1).node().equals(to)) {
                    throw new IOException("Incomplete route");
                }
                return Optional.of(new Route(stops.get(stops.size() - 1).metres(), stops));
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
}
