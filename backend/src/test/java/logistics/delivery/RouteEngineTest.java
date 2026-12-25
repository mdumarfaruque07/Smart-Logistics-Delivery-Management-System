package logistics.delivery;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.endsWith;
import static org.mockito.Mockito.*;

class RouteEngineTest {
    @Test
    void cachedStepsWorkWithoutExecutableAndUseLocalCoordinates(@TempDir Path root) throws IOException {
        Path data = Files.createDirectories(root.resolve("route-engine/data"));
        Files.writeString(data.resolve("roads.txt"), "Depot Park 50\nPark Lake 30\n");
        Files.writeString(data.resolve("locations.csv"), "Depot,1,1\nPark,2,3\nLake,3,4\n");
        RouteCache cache = mock(RouteCache.class);
        when(cache.get(endsWith(":Depot:Lake"))).thenReturn("0 Depot\n50 Park\n80 Lake");

        var engine = new RouteEngine(root.toString(), cache);
        var route = engine.find("Depot", "Lake").orElseThrow();
        assertEquals(80, route.metres());
        assertEquals(new RouteEngine.Position(2, 3), route.stops().get(1).position());
        assertTrue(engine.find("Missing", "Lake").isEmpty());
        verify(cache).get(endsWith(":Depot:Lake"));
        verifyNoMoreInteractions(cache);
    }
}
