package vn.edu.ptit.smartcane.model;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "auth_session", indexes = @Index(name = "idx_refresh_hash", columnList = "refreshHash"))
public class AuthSession {
    @Id public String accessHash;
    @Column(unique = true) public String refreshHash;
    public Long userId;
    public Instant accessExpiresAt, refreshExpiresAt;
    public Boolean revoked;
    @Version public Long version;
    protected AuthSession() {}
    public AuthSession(String accessHash, String refreshHash, Long userId, Instant now) {
        this.accessHash = accessHash;
        this.refreshHash = refreshHash;
        this.userId = userId;
        this.accessExpiresAt = now.plusSeconds(900);
        this.refreshExpiresAt = now.plusSeconds(604800);
        this.revoked = false;
    }
}
