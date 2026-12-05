package vn.edu.ptit.smartcane.api;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class HealthApi {
    private final JdbcTemplate jdbc;
    public HealthApi(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    @GetMapping("/api/health")
    public Map<String, String> health() {
        try {
            jdbc.queryForObject("SELECT 1", Integer.class);
            return Map.of("status", "UP");
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Not ready");
        }
    }
}
