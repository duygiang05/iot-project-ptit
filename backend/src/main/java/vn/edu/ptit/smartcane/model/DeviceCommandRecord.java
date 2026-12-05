package vn.edu.ptit.smartcane.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "device_command")
public class DeviceCommandRecord {
    @Id public String commandId;
    public String deviceId, targetEventId, type, state, voiceStatus;
    public Instant issuedAt, expiresAt, updatedAt, lastAttemptAt, appliedAt;
    public Integer attempts;
    protected DeviceCommandRecord() {}
    public DeviceCommandRecord(String commandId, String deviceId, String targetEventId, String type) {
        this.commandId = commandId;
        this.deviceId = deviceId;
        this.targetEventId = targetEventId;
        this.type = type;
        this.state = "QUEUED";
        this.issuedAt = Instant.now();
        this.expiresAt = issuedAt.plusSeconds(300);
        this.updatedAt = issuedAt;
        this.attempts = 0;
    }
}
