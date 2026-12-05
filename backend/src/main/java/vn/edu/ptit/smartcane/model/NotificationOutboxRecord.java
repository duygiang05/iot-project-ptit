package vn.edu.ptit.smartcane.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "notification_outbox")
public class NotificationOutboxRecord {
    @Id public String eventId;
    public String deviceId, channel, state;
    public Integer attempts;
    public Instant nextAttemptAt, updatedAt;
    protected NotificationOutboxRecord() {}
    public NotificationOutboxRecord(String eventId, String deviceId) {
        this.eventId = eventId;
        this.deviceId = deviceId;
        this.channel = "FAKE";
        this.state = "PENDING";
        this.attempts = 0;
        this.nextAttemptAt = Instant.now();
        this.updatedAt = nextAttemptAt;
    }
}
