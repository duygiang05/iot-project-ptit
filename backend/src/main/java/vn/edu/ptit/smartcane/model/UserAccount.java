package vn.edu.ptit.smartcane.model;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "user_account", uniqueConstraints = @UniqueConstraint(columnNames = "login"))
public class UserAccount {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(nullable = false, unique = true) public String login;
    @Column(nullable = false) public String passwordHash;
    public Boolean enabled;
    public Instant createdAt;
    protected UserAccount() {}
    public UserAccount(String login, String passwordHash) {
        this.login = login;
        this.passwordHash = passwordHash;
        this.enabled = true;
        this.createdAt = Instant.now();
    }
}
