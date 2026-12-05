package vn.edu.ptit.smartcane.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.ptit.smartcane.model.AuthSession;
import vn.edu.ptit.smartcane.model.UserAccount;
import vn.edu.ptit.smartcane.repo.AuthSessionRepository;
import vn.edu.ptit.smartcane.repo.UserAccountRepository;
import vn.edu.ptit.smartcane.repo.DeviceTokenRepository;

@Service
public class AuthService {
    public record Tokens(String accessToken, String refreshToken, Instant accessExpiresAt) {
        @Override public String toString() { return "Tokens[REDACTED]"; }
    }
    private final AuthSessionRepository sessions;
    private final UserAccountRepository users;
    private final DeviceTokenRepository deviceTokens;
    private final SecureRandom random = new SecureRandom();
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(12);
    private final ConcurrentHashMap<String, Instant> blockedUntil = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Integer> failures = new ConcurrentHashMap<>();

    public AuthService(AuthSessionRepository sessions, UserAccountRepository users, DeviceTokenRepository deviceTokens) {
        this.sessions = sessions;
        this.users = users;
        this.deviceTokens = deviceTokens;
    }

    public static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) { throw new IllegalStateException(ex); }
    }

    private String token() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    @Transactional
    public Tokens login(String login, String password) {
        if (login == null || login.length() > 120 || password == null || password.length() > 256)
            throw new IllegalArgumentException("Invalid credentials");
        Instant now = Instant.now();
        if (blockedUntil.getOrDefault(login, Instant.EPOCH).isAfter(now))
            throw new IllegalArgumentException("Invalid credentials");
        UserAccount user = users.findByLogin(login).orElse(null);
        if (user == null || !Boolean.TRUE.equals(user.enabled) || !passwords.matches(password, user.passwordHash)) {
            if (failures.merge(login, 1, Integer::sum) >= 5) {
                blockedUntil.put(login, now.plusSeconds(60));
                failures.remove(login);
            }
            throw new IllegalArgumentException("Invalid credentials");
        }
        failures.remove(login);
        return issue(user.id);
    }

    @Transactional
    public Tokens refresh(String refreshToken) {
        if (refreshToken == null || refreshToken.length() > 200)
            throw new IllegalArgumentException("Invalid refresh token");
        AuthSession old = sessions.findByRefreshHash(hash(refreshToken)).orElse(null);
        if (old == null || Boolean.TRUE.equals(old.revoked) || !old.refreshExpiresAt.isAfter(Instant.now()))
            throw new IllegalArgumentException("Invalid refresh token");
        old.revoked = true;
        sessions.save(old);
        return issue(old.userId);
    }

    @Transactional
    public void logout(String accessToken) {
        if (accessToken == null) return;
        sessions.findById(hash(accessToken)).ifPresent(session -> {
            session.revoked = true;
            sessions.save(session);
            deviceTokens.findByUserIdAndEnabledTrue(session.userId).forEach(token -> {
                token.enabled = false;
                token.updatedAt = Instant.now();
                deviceTokens.save(token);
            });
        });
    }

    public AuthPrincipal authenticate(String accessToken) {
        if (accessToken == null || accessToken.length() > 200) return null;
        AuthSession session = sessions.findById(hash(accessToken)).orElse(null);
        if (session == null || Boolean.TRUE.equals(session.revoked) ||
                !session.accessExpiresAt.isAfter(Instant.now())) return null;
        UserAccount user = users.findById(session.userId).orElse(null);
        return user != null && Boolean.TRUE.equals(user.enabled) ? new AuthPrincipal(user.id, user.login) : null;
    }

    private Tokens issue(Long userId) {
        String access = token(), refresh = token();
        AuthSession session = sessions.save(new AuthSession(hash(access), hash(refresh), userId, Instant.now()));
        return new Tokens(access, refresh, session.accessExpiresAt);
    }
}
