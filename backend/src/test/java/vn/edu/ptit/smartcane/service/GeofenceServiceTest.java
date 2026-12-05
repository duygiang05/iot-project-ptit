package vn.edu.ptit.smartcane.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import vn.edu.ptit.smartcane.model.GeofenceRecord;
import vn.edu.ptit.smartcane.model.TelemetryRecord;
import vn.edu.ptit.smartcane.repo.GeofenceRepository;
import vn.edu.ptit.smartcane.repo.IncidentRepository;

class GeofenceServiceTest {
    @Test void uncertainBoundaryDoesNotRepeatConfirmedExitAlert() {
        GeofenceRepository fences = mock(GeofenceRepository.class);
        IncidentRepository incidents = mock(IncidentRepository.class);
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
        GeofenceRecord fence = new GeofenceRecord("sim-01", 10.0, 106.0, 100, true);
        when(fences.findById("sim-01")).thenReturn(Optional.of(fence));
        GeofenceService service = new GeofenceService(fences, incidents, publisher,
                mock(PlatformTransactionManager.class));
        Instant now = Instant.now();

        service.evaluate(fix(now.minusSeconds(29), 10.0));
        service.evaluate(fix(now.minusSeconds(23), 10.0));
        assertEquals("INSIDE", fence.state);
        service.evaluate(fix(now.minusSeconds(17), 10.002));
        service.evaluate(fix(now.minusSeconds(11), 10.002));
        assertEquals("OUTSIDE", fence.state);
        verify(incidents, times(1)).save(any());

        service.evaluate(fix(now.minusSeconds(5), 10.0009));
        assertEquals("OUTSIDE", fence.state);
        service.evaluate(fix(now.minusSeconds(1), 10.002));
        assertEquals("OUTSIDE", fence.state);
        verify(incidents, times(1)).save(any());
    }

    @Test void confirmedReturnInsideAllowsOneNewExitAlert() {
        GeofenceRepository fences = mock(GeofenceRepository.class);
        IncidentRepository incidents = mock(IncidentRepository.class);
        GeofenceRecord fence = new GeofenceRecord("sim-01", 10.0, 106.0, 100, true);
        when(fences.findById("sim-01")).thenReturn(Optional.of(fence));
        GeofenceService service = new GeofenceService(fences, incidents,
                mock(ApplicationEventPublisher.class), mock(PlatformTransactionManager.class));
        Instant now = Instant.now();

        service.evaluate(fix(now.minusSeconds(28), 10.002));
        service.evaluate(fix(now.minusSeconds(22), 10.002));
        assertEquals("OUTSIDE", fence.state);
        verify(incidents, times(1)).save(any());

        service.evaluate(fix(now.minusSeconds(16), 10.0));
        service.evaluate(fix(now.minusSeconds(10), 10.0));
        assertEquals("INSIDE", fence.state);
        verify(incidents, times(1)).save(any());

        service.evaluate(fix(now.minusSeconds(8), 10.002));
        service.evaluate(fix(now.minusSeconds(2), 10.002));
        assertEquals("OUTSIDE", fence.state);
        verify(incidents, times(2)).save(any());
    }

    private static TelemetryRecord fix(Instant timestamp, double latitude) {
        TelemetryRecord row = new TelemetryRecord("sim-01", timestamp);
        row.latitude = latitude;
        row.longitude = 106.0;
        row.locationSource = "GNSS";
        row.locationAccuracyM = 5.0;
        row.locationTimestamp = timestamp;
        row.simulated = true;
        return row;
    }
}
