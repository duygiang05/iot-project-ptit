package vn.edu.ptit.smartcane.service;

import static org.junit.jupiter.api.Assertions.*;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class PhoneReferenceServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");
    private PhoneReferenceService service() {
        return new PhoneReferenceService(Clock.fixed(NOW, ZoneOffset.UTC));
    }
    private PhoneReferenceService.Input input(Instant time) {
        return new PhoneReferenceService.Input(21.0, 105.0, 25.0, time, true, true);
    }

    @Test void freshReferenceIsSeparateAndRevocable() {
        var refs = service();
        assertNull(refs.get("cane-connect-01"));
        var saved = refs.put("cane-connect-01", input(NOW));
        assertEquals("PHONE_LOCATION", saved.source());
        assertEquals(NOW.plusSeconds(45), saved.expires_at());
        assertNull(refs.get("another-device"));
        refs.revoke("cane-connect-01");
        assertNull(refs.get("cane-connect-01"));
    }

    @Test void invalidConsentCoordinatesAndTimeAreRejected() {
        var refs = service();
        assertThrows(ResponseStatusException.class, () -> refs.put("id",
                new PhoneReferenceService.Input(21.0, 105.0, 25.0, NOW, false, true)));
        assertThrows(ResponseStatusException.class, () -> refs.put("id",
                new PhoneReferenceService.Input(91.0, 105.0, 25.0, NOW, true, true)));
        assertThrows(ResponseStatusException.class, () -> refs.put("id", input(NOW.minusSeconds(31))));
        assertThrows(ResponseStatusException.class, () -> refs.put("id", input(NOW.plusSeconds(6))));
    }

    @Test void outOfOrderUpdateIsRejected() {
        var refs = service();
        refs.put("id", input(NOW));
        assertThrows(ResponseStatusException.class, () -> refs.put("id", input(NOW.minusSeconds(1))));
    }

    @Test void expiredReferenceDisappears() {
        class MovingClock extends Clock {
            Instant now = NOW;
            public ZoneOffset getZone() { return ZoneOffset.UTC; }
            public Clock withZone(java.time.ZoneId zone) { return this; }
            public Instant instant() { return now; }
        }
        MovingClock clock = new MovingClock();
        var refs = new PhoneReferenceService(clock);
        refs.put("id", input(NOW));
        clock.now = NOW.plusSeconds(45);
        assertNull(refs.get("id"));
    }
}
