package vn.edu.ptit.smartcane.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.ptit.smartcane.model.DeviceRecord;
import vn.edu.ptit.smartcane.model.UserAccount;
import vn.edu.ptit.smartcane.model.UserDeviceAccess;
import vn.edu.ptit.smartcane.repo.DeviceRepository;
import vn.edu.ptit.smartcane.repo.UserAccountRepository;
import vn.edu.ptit.smartcane.repo.UserDeviceAccessRepository;

@Component
public class SecurityBootstrap {
    private final UserAccountRepository users;
    private final DeviceRepository devices;
    private final UserDeviceAccessRepository access;
    private final boolean enabled;
    private final String login, password, deviceId, deviceType;

    public SecurityBootstrap(UserAccountRepository users, DeviceRepository devices, UserDeviceAccessRepository access,
            @Value("${smartcane.security.enabled:false}") boolean enabled,
            @Value("${smartcane.security.bootstrap-login:}") String login,
            @Value("${smartcane.security.bootstrap-password:}") String password,
            @Value("${smartcane.security.bootstrap-device-id:}") String deviceId,
            @Value("${smartcane.security.bootstrap-device-type:}") String deviceType) {
        this.users = users;
        this.devices = devices;
        this.access = access;
        this.enabled = enabled;
        this.login = login;
        this.password = password;
        this.deviceId = deviceId;
        this.deviceType = deviceType;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void bootstrap() {
        if (!enabled || users.count() > 0) return;
        if (login.isBlank() || password.length() < 16 || !deviceId.matches("[A-Za-z0-9_-]{1,64}") ||
                !deviceType.matches("REAL|SIM"))
            throw new IllegalStateException("Security bootstrap configuration missing or invalid");
        UserAccount user = users.save(new UserAccount(login, new BCryptPasswordEncoder(12).encode(password)));
        devices.save(new DeviceRecord(deviceId, deviceType));
        access.save(new UserDeviceAccess(user.id, deviceId, "OWNER"));
    }
}
