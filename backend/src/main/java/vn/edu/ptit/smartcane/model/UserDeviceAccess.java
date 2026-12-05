package vn.edu.ptit.smartcane.model;

import jakarta.persistence.*;

@Entity
@Table(name = "user_device_access", uniqueConstraints = @UniqueConstraint(columnNames = {"userId", "deviceId"}))
public class UserDeviceAccess {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    public Long userId;
    public String deviceId, role;
    protected UserDeviceAccess() {}
    public UserDeviceAccess(Long userId, String deviceId, String role) {
        this.userId = userId;
        this.deviceId = deviceId;
        this.role = role;
    }
}
