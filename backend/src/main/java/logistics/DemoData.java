package logistics;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("demo")
class DemoData implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    private final String password;

    DemoData(JdbcTemplate jdbc, PasswordEncoder encoder, @Value("${demo.password}") String password) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (password.isBlank() || password.length() < 12 || password.length() > 128) {
            throw new IllegalArgumentException("DEMO_PASSWORD must contain 12 to 128 characters");
        }
        jdbc.execute("SELECT pg_advisory_xact_lock(21431, 1)");
        if (jdbc.queryForObject("""
                SELECT EXISTS (SELECT FROM users) OR EXISTS (SELECT FROM products)
                    OR EXISTS (SELECT FROM warehouses)
                """, Boolean.class)) {
            return;
        }
        account("customer", "CUSTOMER");
        account("admin", "ADMIN");
        long partner = account("partner", "PARTNER");
        jdbc.update("INSERT INTO partner_positions (partner_id, node) VALUES (?, 'Market')", partner);
        jdbc.update("""
                INSERT INTO warehouses (name, address)
                VALUES ('Central', '12 Centre Road'), ('EastDepot', '8 East Lane')
                """);
        jdbc.update("""
                INSERT INTO products (sku, name) VALUES ('PW-NOTE', 'A5 Notebook'),
                    ('PW-BAG', 'Canvas Backpack'), ('PW-PENS', 'Gel Pen Set'),
                    ('PW-BOTTLE', 'Steel Water Bottle')
                """);
        jdbc.update("""
                INSERT INTO inventory (warehouse_id, sku, available_quantity)
                SELECT w.id, p.sku, CASE WHEN w.name = 'Central' THEN 20 ELSE 12 END
                FROM warehouses w CROSS JOIN products p
                """);
    }

    private long account(String name, String role) {
        return jdbc.queryForObject("INSERT INTO users (email, password_hash, role) VALUES (?, ?, ?) RETURNING id",
                Long.class, name + "@parcelway.test", encoder.encode(password), role);
    }
}
