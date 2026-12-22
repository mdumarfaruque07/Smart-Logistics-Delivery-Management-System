package logistics.auth;

import org.springframework.security.core.Authentication;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
class AuthController {
    private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwords;

    AuthController(JdbcTemplate jdbc, PasswordEncoder passwords) {
        this.jdbc = jdbc;
        this.passwords = passwords;
    }

    record Registration(String email, String password) {}

    @GetMapping("/csrf")
    Map<String, String> csrf(CsrfToken csrf) {
        return Map.of("token", csrf.getToken());
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    void register(@RequestBody Registration registration) {
        String email = registration.email() == null ? "" : registration.email().strip().toLowerCase(Locale.ROOT);
        String password = registration.password();
        if (email.length() > 254 || !EMAIL.matcher(email).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid email");
        }
        if (password == null || password.isBlank() || password.length() < 12 || password.length() > 128) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use a password of 12 to 128 characters");
        }
        int inserted = jdbc.update("""
                INSERT INTO users (email, password_hash, role) VALUES (?, ?, 'CUSTOMER')
                ON CONFLICT (lower(btrim(email))) DO NOTHING
                """, email, passwords.encode(password));
        if (inserted == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered");
        }
    }

    @GetMapping("/me")
    Map<String, String> me(Authentication principal) {
        String role = principal.getAuthorities().iterator().next().getAuthority().replaceFirst("^ROLE_", "");
        return Map.of("email", principal.getName(), "role", role);
    }
}
