package vn.edu.ptit.smartcane.security;

import java.io.IOException;
import java.util.List;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import vn.edu.ptit.smartcane.model.UserDeviceAccess;
import vn.edu.ptit.smartcane.repo.UserDeviceAccessRepository;

@Component
public class BearerFilter extends OncePerRequestFilter {
    private final AuthService auth;
    private final UserDeviceAccessRepository access;
    private final boolean enabled;

    public BearerFilter(AuthService auth, UserDeviceAccessRepository access,
            @Value("${smartcane.security.enabled:false}") boolean enabled) {
        this.auth = auth;
        this.access = access;
        this.enabled = enabled;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        boolean phoneReference = path.matches("/api/devices/[^/]+/phone-reference");
        if ((!enabled && !phoneReference) || "OPTIONS".equals(request.getMethod()) ||
                path.equals("/api/auth/login") || path.equals("/api/auth/refresh") ||
                path.equals("/api/health") || path.equals("/error")) {
            chain.doFilter(request, response);
            return;
        }
        String authorization = request.getHeader("Authorization");
        String token = authorization != null && authorization.startsWith("Bearer ")
                ? authorization.substring(7) : null;
        AuthPrincipal principal = auth.authenticate(token);
        if (principal == null) {
            response.setStatus(401);
            return;
        }
        if (path.startsWith("/api/devices/")) {
            String[] parts = path.split("/");
            String deviceId = parts.length > 3 ? parts[3] : "";
            UserDeviceAccess grant = access.findByUserIdAndDeviceId(principal.userId(), deviceId).orElse(null);
            if (grant == null) {
                response.setStatus(404);
                return;
            }
            boolean writing = !List.of("GET", "HEAD").contains(request.getMethod());
            boolean ownerRequired = path.endsWith("/geofence") || path.endsWith("/phone-reference") ||
                    path.contains("/commands/");
            boolean allowed = !writing || "OWNER".equals(grant.role) ||
                    !ownerRequired && "CAREGIVER".equals(grant.role);
            if (!allowed) {
                response.setStatus(403);
                return;
            }
        }
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, List.of()));
        try {
            chain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
