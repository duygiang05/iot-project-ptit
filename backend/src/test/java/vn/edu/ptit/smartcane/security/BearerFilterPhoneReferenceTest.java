package vn.edu.ptit.smartcane.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.Optional;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import vn.edu.ptit.smartcane.model.UserDeviceAccess;
import vn.edu.ptit.smartcane.repo.UserDeviceAccessRepository;

class BearerFilterPhoneReferenceTest {
    private final AuthService auth = mock(AuthService.class);
    private final UserDeviceAccessRepository grants = mock(UserDeviceAccessRepository.class);
    private final BearerFilter filter = new BearerFilter(auth, grants, false);

    @Test void devProfileStillRejectsAnonymousReferenceRead() throws Exception {
        var request = new MockHttpServletRequest("GET", "/api/devices/real/phone-reference");
        var response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);
        filter.doFilter(request, response, chain);
        assertEquals(401, response.getStatus());
        verifyNoInteractions(chain);
    }

    @Test void caregiverCannotWriteReferenceEvenInDevProfile() throws Exception {
        var request = new MockHttpServletRequest("PUT", "/api/devices/real/phone-reference");
        request.addHeader("Authorization", "Bearer test-token");
        when(auth.authenticate("test-token")).thenReturn(new AuthPrincipal(1L, "caregiver"));
        when(grants.findByUserIdAndDeviceId(1L, "real"))
                .thenReturn(Optional.of(new UserDeviceAccess(1L, "real", "CAREGIVER")));
        var response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);
        filter.doFilter(request, response, chain);
        assertEquals(403, response.getStatus());
        verifyNoInteractions(chain);
    }
}
