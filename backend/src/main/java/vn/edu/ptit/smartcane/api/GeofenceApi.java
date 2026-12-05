package vn.edu.ptit.smartcane.api;

import java.time.Instant;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import vn.edu.ptit.smartcane.model.GeofenceRecord;
import vn.edu.ptit.smartcane.repo.GeofenceRepository;

@RestController
@RequestMapping("/api/devices/{id}/geofence")
public class GeofenceApi {
    public record GeofenceRequest(Double centerLat, Double centerLon, Double radiusM,
                                  Boolean enabled, Long version) {}
    public record GeofenceResponse(String deviceId, Double centerLat, Double centerLon,
                                   Double radiusM, Boolean enabled, Long version, String state) {}

    private final GeofenceRepository repository;
    public GeofenceApi(GeofenceRepository repository) { this.repository = repository; }

    @GetMapping
    public GeofenceResponse get(@PathVariable String id) {
        GeofenceRecord fence = repository.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "No geofence"));
        return toResponse(fence);
    }

    @PutMapping
    public GeofenceResponse put(@PathVariable String id, @RequestBody GeofenceRequest request) {
        if (!id.matches("[A-Za-z0-9_-]{1,64}") || request.centerLat() == null ||
                request.centerLon() == null || request.radiusM() == null || request.enabled() == null ||
                !Double.isFinite(request.centerLat()) || !Double.isFinite(request.centerLon()) ||
                !Double.isFinite(request.radiusM()) || request.centerLat() < -90 || request.centerLat() > 90 ||
                request.centerLon() < -180 || request.centerLon() > 180 ||
                request.radiusM() < 20 || request.radiusM() > 50000)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid geofence");
        GeofenceRecord fence = repository.findById(id).orElse(null);
        if (fence == null) {
            if (request.version() != null && request.version() != 0)
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Version mismatch");
            fence = new GeofenceRecord(id, request.centerLat(), request.centerLon(), request.radiusM(), request.enabled());
        } else {
            if (request.version() == null || !request.version().equals(fence.version))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Version mismatch");
            fence.centerLat = request.centerLat();
            fence.centerLon = request.centerLon();
            fence.radiusM = request.radiusM();
            fence.enabled = request.enabled();
            fence.version++;
            fence.state = "UNKNOWN";
            fence.pendingSince = null;
            fence.lastLocationTimestamp = null;
            fence.updatedAt = Instant.now();
        }
        return toResponse(repository.save(fence));
    }

    private GeofenceResponse toResponse(GeofenceRecord fence) {
        return new GeofenceResponse(fence.deviceId, fence.centerLat, fence.centerLon, fence.radiusM,
                fence.enabled, fence.version, fence.state);
    }
}
