package vn.edu.ptit.smartcane.api;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import vn.edu.ptit.smartcane.security.AuthPrincipal;
import vn.edu.ptit.smartcane.security.AuthService;

@RestController
@RequestMapping("/api/auth")
public class AuthApi {
    public record LoginRequest(String login, String password) {
        @Override public String toString() { return "LoginRequest[REDACTED]"; }
    }
    public record RefreshRequest(String refreshToken) {
        @Override public String toString() { return "RefreshRequest[REDACTED]"; }
    }
    private final AuthService service;
    public AuthApi(AuthService service) { this.service = service; }

    @PostMapping("/login")
    public AuthService.Tokens login(@RequestBody LoginRequest request) {
        try { return service.login(request.login(), request.password()); }
        catch (IllegalArgumentException ex) { throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials"); }
    }

    @PostMapping("/refresh")
    public AuthService.Tokens refresh(@RequestBody RefreshRequest request) {
        try { return service.refresh(request.refreshToken()); }
        catch (IllegalArgumentException ex) { throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid refresh token"); }
    }

    @PostMapping("/logout")
    public void logout(@RequestHeader("Authorization") String authorization) {
        service.logout(authorization.startsWith("Bearer ") ? authorization.substring(7) : null);
    }

    @GetMapping("/me")
    public Map<String, Object> me(Authentication authentication) {
        AuthPrincipal user = (AuthPrincipal) authentication.getPrincipal();
        return Map.of("id", user.userId(), "login", user.login());
    }
}
