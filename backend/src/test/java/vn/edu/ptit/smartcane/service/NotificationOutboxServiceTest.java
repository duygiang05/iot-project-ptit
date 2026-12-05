package vn.edu.ptit.smartcane.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import vn.edu.ptit.smartcane.model.IncidentRecord;
import vn.edu.ptit.smartcane.model.NotificationOutboxRecord;
import vn.edu.ptit.smartcane.repo.IncidentRepository;
import vn.edu.ptit.smartcane.repo.NotificationOutboxRepository;

class NotificationOutboxServiceTest {
    @Test void fakeProviderRecordsAcceptanceWithoutNetwork() throws Exception {
        NotificationOutboxRepository rows = mock(NotificationOutboxRepository.class);
        IncidentRepository incidents = mock(IncidentRepository.class);
        NotificationProvider fake = mock(NotificationProvider.class);
        when(fake.channel()).thenReturn("FAKE");
        NotificationOutboxRecord row = new NotificationOutboxRecord("event-1", "sim-01");
        IncidentRecord incident = new IncidentRecord("event-1", "sim-01", "SOS", Instant.now());
        incident.simulated = true;
        when(rows.findByState("PENDING")).thenReturn(List.of(row));
        when(incidents.findByEventId("event-1")).thenReturn(Optional.of(incident));
        new NotificationOutboxService(rows, incidents, fake).deliver();
        assertEquals("ACCEPTED_FAKE", row.state);
        verify(fake).accept(incident, null);
    }

    @Test void productionProviderLeavesRowForPerRecipientWorker() throws Exception {
        NotificationOutboxRepository rows = mock(NotificationOutboxRepository.class);
        IncidentRepository incidents = mock(IncidentRepository.class);
        NotificationProvider fcm = mock(NotificationProvider.class);
        when(fcm.channel()).thenReturn("FCM");
        NotificationOutboxRecord row = new NotificationOutboxRecord("event-2", "sim-01");
        IncidentRecord incident = new IncidentRecord("event-2", "sim-01", "SOS", Instant.now());
        incident.simulated = true;
        when(rows.findByState("PENDING")).thenReturn(List.of(row));
        when(incidents.findByEventId("event-2")).thenReturn(Optional.of(incident));
        new NotificationOutboxService(rows, incidents, fcm).deliver();
        assertEquals("PENDING", row.state);
        verify(fcm, never()).accept(any(), any());
    }

    @Test void temporaryFailureBacksOffAndRetryCanSucceed() throws Exception {
        NotificationOutboxRepository rows = mock(NotificationOutboxRepository.class);
        IncidentRepository incidents = mock(IncidentRepository.class);
        NotificationProvider fake = mock(NotificationProvider.class);
        when(fake.channel()).thenReturn("FAKE");
        NotificationOutboxRecord row = new NotificationOutboxRecord("event-retry", "sim-01");
        IncidentRecord incident = new IncidentRecord("event-retry", "sim-01", "SOS", Instant.now());
        when(rows.findByState("PENDING")).thenReturn(List.of(row));
        when(incidents.findByEventId(row.eventId)).thenReturn(Optional.of(incident));
        doThrow(new IllegalStateException("temporary")).doNothing().when(fake).accept(incident, null);
        NotificationOutboxService service = new NotificationOutboxService(rows, incidents, fake);

        service.deliver();
        assertEquals("PENDING", row.state);
        assertEquals(1, row.attempts);
        assertTrue(row.nextAttemptAt.isAfter(Instant.now()));
        service.deliver();
        verify(fake, times(1)).accept(incident, null);

        row.nextAttemptAt = Instant.now().minusSeconds(1);
        service.deliver();
        assertEquals("ACCEPTED_FAKE", row.state);
        assertEquals(2, row.attempts);
        verify(fake, times(2)).accept(incident, null);
    }

    @Test void fifthFailureMovesToFailedWithoutFurtherAttempt() throws Exception {
        NotificationOutboxRepository rows = mock(NotificationOutboxRepository.class);
        IncidentRepository incidents = mock(IncidentRepository.class);
        NotificationProvider fake = mock(NotificationProvider.class);
        when(fake.channel()).thenReturn("FAKE");
        NotificationOutboxRecord row = new NotificationOutboxRecord("event-failed", "sim-01");
        row.attempts = 4;
        IncidentRecord incident = new IncidentRecord("event-failed", "sim-01", "SOS", Instant.now());
        when(rows.findByState("PENDING")).thenAnswer(invocation ->
                "PENDING".equals(row.state) ? List.of(row) : List.of());
        when(incidents.findByEventId(row.eventId)).thenReturn(Optional.of(incident));
        doThrow(new IllegalStateException("offline")).when(fake).accept(incident, null);
        NotificationOutboxService service = new NotificationOutboxService(rows, incidents, fake);

        service.deliver();
        assertEquals("FAILED", row.state);
        assertEquals(5, row.attempts);
        service.deliver();
        verify(fake, times(1)).accept(incident, null);
    }
}
