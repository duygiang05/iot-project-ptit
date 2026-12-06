package vn.edu.ptit.smartcane.api;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import vn.edu.ptit.smartcane.model.IncidentRecord;
import vn.edu.ptit.smartcane.model.TelemetryRecord;
import vn.edu.ptit.smartcane.repo.IncidentRepository;
import vn.edu.ptit.smartcane.repo.TelemetryRepository;
import vn.edu.ptit.smartcane.service.PhoneLocationService;

@RestController
@RequestMapping("/api/devices")
public class ReadApi {

    private static final int MAX_LIMIT = 500;
    private static final Duration ONLINE_THRESHOLD = Duration.ofSeconds(15);

    private final TelemetryRepository telemetry;
    private final IncidentRepository incidents;
    private final PhoneLocationService phoneLocation;

    public ReadApi(TelemetryRepository telemetry, IncidentRepository incidents) {
        this(telemetry, incidents, null);
    }

    @Autowired
    public ReadApi(TelemetryRepository telemetry, IncidentRepository incidents, PhoneLocationService phoneLocation) {
        this.telemetry = telemetry;
        this.incidents = incidents;
        this.phoneLocation = phoneLocation;
    }

    // Return a single object (not a one-element array) or HTTP 404.
    @GetMapping("/{id}/telemetry/latest")
    public ResponseEntity<TelemetryRecord> latest(@PathVariable String id) {
        List<TelemetryRecord> rows = telemetry.findByDeviceIdOrderByReceivedAtDesc(
                id, PageRequest.of(0, 1));
        return rows.isEmpty() ? ResponseEntity.notFound().build() : ResponseEntity.ok(rows.get(0));
    }

    // Both dates use ISO 8601, e.g. 2026-10-26T00:00:00Z.
    @GetMapping("/{id}/telemetry")
    public List<TelemetryRecord> history(
            @PathVariable String id,
            @RequestParam Instant from,
            @RequestParam Instant to,
            @RequestParam(defaultValue = "100") int limit) {
        if (from.isAfter(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "from must not be after to");
        }
        return telemetry.findByDeviceIdAndReceivedAtBetweenOrderByReceivedAtDesc(
                id, from, to, PageRequest.of(0, bounded(limit, MAX_LIMIT)));
    }

    @GetMapping("/{id}/incidents")
    public List<IncidentRecord> incidents(
            @PathVariable String id,
            @RequestParam(defaultValue = "20") int limit) {
        return incidents.findByDeviceIdOrderByReceivedAtDesc(
                id, PageRequest.of(0, bounded(limit, 100)));
    }

    // A telemetry-age heuristic, NOT an MQTT Last Will based online status.
    @GetMapping("/{id}/status")
    public Map<String, Object> status(@PathVariable String id) {
        List<TelemetryRecord> rows = telemetry.findByDeviceIdOrderByReceivedAtDesc(
                id, PageRequest.of(0, 1));
        Instant lastSeen = rows.isEmpty() ? null : rows.get(0).receivedAt;
        boolean online = lastSeen != null
                && lastSeen.isAfter(Instant.now().minus(ONLINE_THRESHOLD));
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("device_id", id);
        response.put("online", online);
        response.put("last_seen", lastSeen);
        response.put("status_source", "telemetry_freshness");
        response.put("network_type", rows.isEmpty() ? "UNKNOWN" :
                rows.get(0).networkType == null ? "UNKNOWN" : rows.get(0).networkType);
        response.put("simulated", rows.isEmpty() ? null : rows.get(0).simulated);
        return response;
    }

    @GetMapping("/{id}/location/latest")
    public Map<String, Object> latestLocation(@PathVariable String id) {
        if (phoneLocation != null) {
            PhoneLocationService.Fix fix = phoneLocation.getFresh(id);
            if (fix != null) {
                Map<String, Object> result = new LinkedHashMap<>();
                result.put("device_id", id);
                result.put("source", "PHONE_GPS");
                result.put("latitude", fix.latitude());
                result.put("longitude", fix.longitude());
                result.put("location_timestamp", fix.measuredAt());
                result.put("age_ms", Math.max(0, Duration.between(fix.measuredAt(), Instant.now()).toMillis()));
                result.put("accuracy_m", fix.accuracyM());
                return result;
            }
        }
        List<TelemetryRecord> rows = telemetry.findBestLocation(
                id, PageRequest.of(0, 1));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("device_id", id);
        if (rows.isEmpty()) {
            result.put("source", "NONE");
            result.put("latitude", null);
            result.put("longitude", null);
            result.put("location_timestamp", null);
            result.put("age_ms", null);
            return result;
        }
        TelemetryRecord row = rows.get(0);
        boolean missingRealV5Time = Integer.valueOf(5).equals(row.schemaVersion) &&
                Boolean.FALSE.equals(row.simulated) && row.locationTimestamp == null;
        Instant fixTime = missingRealV5Time ? null : row.locationTimestamp != null ? row.locationTimestamp :
                row.deviceTimestamp != null ? row.deviceTimestamp : row.receivedAt;
        Long ageMs = fixTime == null ? null : Math.max(0, Duration.between(fixTime, Instant.now()).toMillis());
        String source = ageMs == null || ageMs > 30_000 || "LAST_KNOWN".equals(row.locationSource)
                ? "LAST_KNOWN" : row.locationSource == null ? "GNSS" : row.locationSource;
        result.put("source", source);
        result.put("latitude", row.latitude);
        result.put("longitude", row.longitude);
        result.put("location_timestamp", fixTime);
        result.put("age_ms", ageMs);
        result.put("accuracy_m", row.locationAccuracyM);
        result.put("gps_satellites", row.gpsSatellites);
        result.put("gps_hdop", row.gpsHdop);
        return result;
    }

    @GetMapping("/{id}/locations")
    public List<Map<String, Object>> locations(@PathVariable String id, @RequestParam Instant from,
            @RequestParam Instant to, @RequestParam(defaultValue = "100") int limit) {
        if (from.isAfter(to) || Duration.between(from, to).toDays() > 7)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid time window");
        return telemetry.findByDeviceIdAndReceivedAtBetweenAndLatitudeIsNotNullAndLongitudeIsNotNullOrderByReceivedAtDesc(
                id, from, to, PageRequest.of(0, bounded(limit, MAX_LIMIT))).stream().map(row -> {
                    Map<String, Object> point = new LinkedHashMap<>();
                    point.put("latitude", row.latitude);
                    point.put("longitude", row.longitude);
                    point.put("source", row.locationSource == null ? "GNSS" : row.locationSource);
                    point.put("location_timestamp", row.locationTimestamp != null ? row.locationTimestamp : row.receivedAt);
                    point.put("accuracy_m", row.locationAccuracyM);
                    return point;
                }).toList();
    }

    private int bounded(int limit, int max) {
        if (limit < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "limit must be >= 1");
        }
        return Math.min(limit, max);
    }
}
