package vn.edu.ptit.smartcane.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "device_token", indexes = @Index(name = "idx_token_user", columnList = "userId"))
public class DeviceTokenRecord {
    @Id public String installationId;
    public Long userId;
    @JsonIgnore public String token;
    @Column(unique = true) public String tokenHash;
    public Boolean enabled;
    public Instant updatedAt;
    protected DeviceTokenRecord() {}
    public DeviceTokenRecord(String installationId, Long userId, String token, String tokenHash) {
        this.installationId = installationId;
        this.userId = userId;
        this.token = token;
        this.tokenHash = tokenHash;
        this.enabled = true;
        this.updatedAt = Instant.now();
    }
}
