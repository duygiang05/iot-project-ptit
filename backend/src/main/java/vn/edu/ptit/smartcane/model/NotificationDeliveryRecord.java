package vn.edu.ptit.smartcane.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "notification_delivery")
public class NotificationDeliveryRecord {
    @Id public String id;
    public String eventId, deviceId, installationId, state, leaseId;
    public Integer attempts;
    public Instant nextAttemptAt, leaseUntil, updatedAt;

    protected NotificationDeliveryRecord() {}
    public NotificationDeliveryRecord(String eventId, String deviceId, String installationId) {
        this.id = eventId + "|" + installationId;
        this.eventId = eventId;
        this.deviceId = deviceId;
        this.installationId = installationId;
        this.state = "PENDING";
        this.attempts = 0;
        this.nextAttemptAt = Instant.now();
        this.updatedAt = nextAttemptAt;
    }
}
