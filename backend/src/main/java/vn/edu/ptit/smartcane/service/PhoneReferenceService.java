package vn.edu.ptit.smartcane.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Ephemeral, explicitly shared phone position. Never feeds telemetry or geofencing. */
@Service
public class PhoneReferenceService {
    public record Input(Double latitude, Double longitude, Double accuracy_m, Instant measured_at,
                        Boolean consent, Boolean co_located) {}
    public record Reference(String device_id, String source, double latitude, double longitude,
                            double accuracy_m, Instant measured_at, Instant expires_at, long age_ms) {}
    private record Entry(Input input, Instant expiresAt, Instant receivedAt) {}
    private static final Duration TTL = Duration.ofSeconds(45);
    private final ConcurrentHashMap<String, Entry> entries = new ConcurrentHashMap<>();
    private final Clock clock;

    public PhoneReferenceService() { this(Clock.systemUTC()); }
    PhoneReferenceService(Clock clock) { this.clock = clock; }

    public Reference get(String deviceId) {
        Instant now = clock.instant();
        Entry entry = entries.get(deviceId);
        if (entry == null) return null;
        if (!entry.expiresAt.isAfter(now)) {
            entries.remove(deviceId, entry);
            return null;
        }
        return toReference(deviceId, entry, now);
    }

    public synchronized Reference put(String deviceId, Input input) {
        Instant now = clock.instant();
        if (input == null || !Boolean.TRUE.equals(input.consent()) ||
                !Boolean.TRUE.equals(input.co_located()) || input.latitude() == null ||
                input.longitude() == null || input.accuracy_m() == null || input.measured_at() == null ||
                !Double.isFinite(input.latitude()) || !Double.isFinite(input.longitude()) ||
                !Double.isFinite(input.accuracy_m()) || input.latitude() < -90 || input.latitude() > 90 ||
                input.longitude() < -180 || input.longitude() > 180 ||
                input.accuracy_m() < 0 || input.accuracy_m() > 10_000 ||
                input.measured_at().isBefore(now.minusSeconds(30)) ||
                input.measured_at().isAfter(now.plusSeconds(5)))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid phone reference");
        Entry prior = entries.get(deviceId);
        if (prior != null && prior.expiresAt.isAfter(now)) {
            if (!input.measured_at().isAfter(prior.input.measured_at()))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Older phone reference");
            if (prior.receivedAt.plusSeconds(2).isAfter(now))
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Share too frequently");
        }
        Entry entry = new Entry(input, now.plus(TTL), now);
        entries.put(deviceId, entry);
        return toReference(deviceId, entry, now);
    }

    public void revoke(String deviceId) { entries.remove(deviceId); }

    private static Reference toReference(String id, Entry entry, Instant now) {
        Input value = entry.input;
        return new Reference(id, "PHONE_LOCATION", value.latitude(), value.longitude(),
                value.accuracy_m(), value.measured_at(), entry.expiresAt,
                Math.max(0, Duration.between(value.measured_at(), now).toMillis()));
    }
}
