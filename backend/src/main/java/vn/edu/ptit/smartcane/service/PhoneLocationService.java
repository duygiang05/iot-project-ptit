package vn.edu.ptit.smartcane.service;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Stores live phone-assisted A-GPS coordinates for indoor/outdoor positioning. */
@Service
public class PhoneLocationService {
    public record Fix(
            String deviceId,
            double latitude,
            double longitude,
            double accuracyM,
            Instant measuredAt) {}

    private static final Duration MAX_AGE = Duration.ofMinutes(5);
    private final ConcurrentHashMap<String, Fix> latest = new ConcurrentHashMap<>();

    public Fix update(String deviceId, Double latitude, Double longitude, Double accuracyM) {
        if (deviceId == null || !deviceId.matches("[A-Za-z0-9_-]{1,64}")
                || latitude == null || longitude == null
                || !Double.isFinite(latitude) || !Double.isFinite(longitude)
                || latitude < -90.0 || latitude > 90.0
                || longitude < -180.0 || longitude > 180.0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid coordinates");
        }
        double acc = (accuracyM != null && Double.isFinite(accuracyM) && accuracyM >= 0 && accuracyM <= 10000)
                ? accuracyM : 15.0;
        Fix fix = new Fix(deviceId, latitude, longitude, acc, Instant.now());
        latest.put(deviceId, fix);
        return fix;
    }

    public Fix getFresh(String deviceId) {
        Fix fix = latest.get(deviceId);
        if (fix == null) return null;
        if (fix.measuredAt().isBefore(Instant.now().minus(MAX_AGE))) {
            latest.remove(deviceId, fix);
            return null;
        }
        return fix;
    }
}
