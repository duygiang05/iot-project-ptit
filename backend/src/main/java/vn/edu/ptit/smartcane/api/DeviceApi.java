package vn.edu.ptit.smartcane.api;

import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.ptit.smartcane.model.DeviceRecord;
import vn.edu.ptit.smartcane.repo.DeviceRepository;
import vn.edu.ptit.smartcane.repo.UserDeviceAccessRepository;
import vn.edu.ptit.smartcane.security.AuthPrincipal;

@RestController
@RequestMapping("/api/devices")
public class DeviceApi {
    public record DeviceItem(String deviceId, String displayName, String type, String role) {}
    private final UserDeviceAccessRepository grants;
    private final DeviceRepository devices;
    public DeviceApi(UserDeviceAccessRepository grants, DeviceRepository devices) {
        this.grants = grants;
        this.devices = devices;
    }

    @GetMapping
    public List<DeviceItem> list(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof AuthPrincipal principal))
            return List.of();
        return grants.findByUserId(principal.userId()).stream().flatMap(grant ->
                devices.findById(grant.deviceId).filter(d -> Boolean.TRUE.equals(d.enabled))
                        .stream().map(device -> new DeviceItem(device.deviceId,
                                device.displayName, device.type, grant.role))).toList();
    }
}
