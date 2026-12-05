package vn.edu.ptit.smartcane.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "geofence")
public class GeofenceRecord {
    @Id public String deviceId;
    public Double centerLat, centerLon, radiusM;
    public Boolean enabled;
    public Long version;
    public String state;
    public Instant pendingSince, lastLocationTimestamp, lastTransitionAt, updatedAt;

    protected GeofenceRecord() {}

    public GeofenceRecord(String deviceId, double lat, double lon, double radiusM, boolean enabled) {
        this.deviceId = deviceId;
        this.centerLat = lat;
        this.centerLon = lon;
        this.radiusM = radiusM;
        this.enabled = enabled;
        this.version = 1L;
        this.state = "UNKNOWN";
        this.updatedAt = Instant.now();
    }
}
