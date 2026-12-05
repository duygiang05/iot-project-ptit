package vn.edu.ptit.smartcane.api;

import java.time.Instant;
import java.util.Map;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import vn.edu.ptit.smartcane.model.DeviceTokenRecord;
import vn.edu.ptit.smartcane.repo.DeviceTokenRepository;
import vn.edu.ptit.smartcane.security.AuthPrincipal;
import vn.edu.ptit.smartcane.security.AuthService;

@RestController
@RequestMapping("/api/me/installations")
public class PushTokenApi {
    public record InstallationItem(String installationId, boolean enabled, Instant updatedAt) {}
    public record TokenRequest(String token) {
        @Override public String toString() { return "TokenRequest[REDACTED]"; }
    }
    private final DeviceTokenRepository tokens;
    public PushTokenApi(DeviceTokenRepository tokens) { this.tokens = tokens; }

    @GetMapping
    public List<InstallationItem> list(Authentication auth) {
        AuthPrincipal principal = principal(auth);
        return tokens.findByUserId(principal.userId()).stream()
                .map(row -> new InstallationItem(row.installationId, Boolean.TRUE.equals(row.enabled), row.updatedAt))
                .toList();
    }

    @PutMapping("/{installationId}/push-token")
    @Transactional
    public Map<String, Object> register(@PathVariable String installationId, @RequestBody TokenRequest request,
            Authentication auth) {
        AuthPrincipal principal = principal(auth);
        if (!installationId.matches("[A-Za-z0-9_-]{1,64}") || request.token() == null ||
                request.token().length() < 20 || request.token().length() > 4096)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid installation/token");
        String hash = AuthService.hash(request.token());
        DeviceTokenRecord collision = tokens.findByTokenHash(hash).orElse(null);
        if (collision != null && !collision.installationId.equals(installationId))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Token belongs to another installation");
        DeviceTokenRecord row = tokens.findById(installationId).orElse(null);
        if (row != null && !row.userId.equals(principal.userId()))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Installation not found");
        if (row == null) row = new DeviceTokenRecord(installationId, principal.userId(), request.token(), hash);
        else {
            row.token = request.token();
            row.tokenHash = hash;
            row.enabled = true;
            row.updatedAt = Instant.now();
        }
        tokens.save(row);
        return Map.of("installation_id", installationId, "registered", true);
    }

    @DeleteMapping("/{installationId}/push-token")
    @Transactional
    public void revoke(@PathVariable String installationId, Authentication auth) {
        AuthPrincipal principal = principal(auth);
        DeviceTokenRecord row = tokens.findById(installationId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Installation not found"));
        if (!row.userId.equals(principal.userId()))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Installation not found");
        row.enabled = false;
        row.updatedAt = Instant.now();
        tokens.save(row);
    }

    private AuthPrincipal principal(Authentication auth) {
        if (auth == null || !(auth.getPrincipal() instanceof AuthPrincipal principal))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        return principal;
    }
}
