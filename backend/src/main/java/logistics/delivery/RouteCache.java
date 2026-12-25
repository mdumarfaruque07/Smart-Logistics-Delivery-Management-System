package logistics.delivery;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import redis.clients.jedis.DefaultJedisClientConfig;
import redis.clients.jedis.HostAndPort;
import redis.clients.jedis.JedisPooled;
import redis.clients.jedis.exceptions.JedisException;

import java.util.function.Supplier;

@Component
class RouteCache {
    private static final Logger log = LoggerFactory.getLogger(RouteCache.class);
    private final JedisPooled redis;
    private volatile long retryAt;

    RouteCache(@Value("${routing.redis.host:}") String host,
               @Value("${routing.redis.port:6379}") int port) {
        redis = host.isBlank() ? null : new JedisPooled(new HostAndPort(host, port),
                DefaultJedisClientConfig.builder().connectionTimeoutMillis(300).socketTimeoutMillis(300).build());
    }

    String get(String key) {
        return attempt(() -> redis.get(key));
    }

    void put(String key, String steps) {
        attempt(() -> redis.setex(key, 3600, steps));
    }

    private String attempt(Supplier<String> operation) {
        if (redis == null || System.currentTimeMillis() < retryAt) {
            return null;
        }
        try {
            return operation.get();
        } catch (JedisException unavailable) {
            retryAt = System.currentTimeMillis() + 30_000;
            log.warn("Redis unavailable. Using local routing for 30 seconds.");
            return null;
        }
    }

    @PreDestroy
    void close() {
        if (redis != null) {
            redis.close();
        }
    }
}
