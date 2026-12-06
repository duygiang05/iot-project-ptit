package vn.edu.ptit.smartcane.api;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import vn.edu.ptit.smartcane.model.UserDeviceAccess;
import vn.edu.ptit.smartcane.repo.DeviceRepository;
import vn.edu.ptit.smartcane.repo.UserDeviceAccessRepository;
import vn.edu.ptit.smartcane.security.AuthPrincipal;
import vn.edu.ptit.smartcane.service.PhoneReferenceService;

@RestController
@RequestMapping("/api/devices/{id}/phone-reference")
public class PhoneReferenceApi {
    private final PhoneReferenceService references;
    private final DeviceRepository devices;
    private final UserDeviceAccessRepository grants;
    public PhoneReferenceApi(PhoneReferenceService references, DeviceRepository devices,
                             UserDeviceAccessRepository grants) {
        this.references = references; this.devices = devices; this.grants = grants;
    }

    private void authorize(String id, Authentication authentication, boolean write) {
        if (authentication == null || !(authentication.getPrincipal() instanceof AuthPrincipal principal))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        UserDeviceAccess grant = grants.findByUserIdAndDeviceId(principal.userId(), id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var device = devices.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!Boolean.TRUE.equals(device.enabled) || !"REAL".equals(device.type))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (write && !"OWNER".equals(grant.role))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    @GetMapping
    public ResponseEntity<PhoneReferenceService.Reference> get(@PathVariable String id, Authentication authentication) {
        authorize(id, authentication, false);
        PhoneReferenceService.Reference reference = references.get(id);
        return reference == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(reference);
    }

    @PutMapping
    public PhoneReferenceService.Reference put(@PathVariable String id, Authentication authentication,
            @RequestBody PhoneReferenceService.Input input) {
        authorize(id, authentication, true);
        return references.put(id, input);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id, Authentication authentication) {
        authorize(id, authentication, true);
        references.revoke(id);
    }
}
