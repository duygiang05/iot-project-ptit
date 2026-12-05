package vn.edu.ptit.smartcane.model;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "device")
public class DeviceRecord {
    @Id public String deviceId;
    public String displayName, type;
    public Boolean enabled;
    public Instant createdAt;
    protected DeviceRecord() {}
    public DeviceRecord(String deviceId, String type) {
        this.deviceId = deviceId;
        this.displayName = deviceId;
        this.type = type;
        this.enabled = true;
        this.createdAt = Instant.now();
    }
}
