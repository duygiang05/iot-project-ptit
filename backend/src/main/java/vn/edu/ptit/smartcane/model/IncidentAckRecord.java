package vn.edu.ptit.smartcane.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "incident_ack")
public class IncidentAckRecord {
    @Id public String eventId;
    public String deviceId, acknowledgedBy, commandId;
    public Instant acknowledgedAt;
    protected IncidentAckRecord() {}
    public IncidentAckRecord(String eventId, String deviceId, String actor, String commandId) {
        this.eventId = eventId;
        this.deviceId = deviceId;
        this.acknowledgedBy = actor;
        this.commandId = commandId;
        this.acknowledgedAt = Instant.now();
    }
}
