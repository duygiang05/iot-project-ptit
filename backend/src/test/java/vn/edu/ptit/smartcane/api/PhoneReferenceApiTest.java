package vn.edu.ptit.smartcane.api;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.web.server.ResponseStatusException;
import vn.edu.ptit.smartcane.model.DeviceRecord;
import vn.edu.ptit.smartcane.model.UserDeviceAccess;
import vn.edu.ptit.smartcane.repo.DeviceRepository;
import vn.edu.ptit.smartcane.repo.UserDeviceAccessRepository;
import vn.edu.ptit.smartcane.security.AuthPrincipal;
import vn.edu.ptit.smartcane.service.PhoneReferenceService;

class PhoneReferenceApiTest {
    private final DeviceRepository devices = mock(DeviceRepository.class);
    private final UserDeviceAccessRepository grants = mock(UserDeviceAccessRepository.class);
    private final PhoneReferenceService refs = mock(PhoneReferenceService.class);
    private final PhoneReferenceApi api = new PhoneReferenceApi(refs, devices, grants);
    private final UsernamePasswordAuthenticationToken auth =
            new UsernamePasswordAuthenticationToken(new AuthPrincipal(1L, "owner"), null);

    @Test void anonymousAndNoGrantAreDenied() {
        assertEquals(401, assertThrows(ResponseStatusException.class, () -> api.get("real", null)).getStatusCode().value());
        assertEquals(404, assertThrows(ResponseStatusException.class, () -> api.get("real", auth)).getStatusCode().value());
    }

    @Test void simulatorAndViewerCannotWrite() {
        when(grants.findByUserIdAndDeviceId(1L, "real"))
                .thenReturn(Optional.of(new UserDeviceAccess(1L, "real", "VIEWER")));
        when(devices.findById("real")).thenReturn(Optional.of(new DeviceRecord("real", "SIM")));
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> api.put("real", auth, null)).getStatusCode().value());
        when(devices.findById("real")).thenReturn(Optional.of(new DeviceRecord("real", "REAL")));
        assertEquals(403, assertThrows(ResponseStatusException.class,
                () -> api.put("real", auth, null)).getStatusCode().value());
        verifyNoInteractions(refs);
    }

    @Test void ownerCanRevokeAndGrantedViewerCanRead() {
        when(grants.findByUserIdAndDeviceId(1L, "real"))
                .thenReturn(Optional.of(new UserDeviceAccess(1L, "real", "VIEWER")));
        when(devices.findById("real")).thenReturn(Optional.of(new DeviceRecord("real", "REAL")));
        assertEquals(204, api.get("real", auth).getStatusCode().value());
        when(grants.findByUserIdAndDeviceId(1L, "real"))
                .thenReturn(Optional.of(new UserDeviceAccess(1L, "real", "OWNER")));
        api.delete("real", auth);
        verify(refs).revoke("real");
    }
}
