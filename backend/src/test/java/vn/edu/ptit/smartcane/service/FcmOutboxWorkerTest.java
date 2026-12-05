package vn.edu.ptit.smartcane.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import java.io.IOException;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import vn.edu.ptit.smartcane.model.DeviceTokenRecord;
import vn.edu.ptit.smartcane.model.IncidentRecord;
import vn.edu.ptit.smartcane.model.NotificationDeliveryRecord;
import vn.edu.ptit.smartcane.model.NotificationOutboxRecord;
import vn.edu.ptit.smartcane.model.UserDeviceAccess;
import vn.edu.ptit.smartcane.repo.DeviceTokenRepository;
import vn.edu.ptit.smartcane.repo.IncidentRepository;
import vn.edu.ptit.smartcane.repo.NotificationDeliveryRepository;
import vn.edu.ptit.smartcane.repo.NotificationOutboxRepository;
import vn.edu.ptit.smartcane.repo.UserDeviceAccessRepository;

class FcmOutboxWorkerTest {
    private static TransactionTemplate immediateTransactions() {
        TransactionTemplate tx = mock(TransactionTemplate.class);
        TransactionStatus status = mock(TransactionStatus.class);
        when(tx.execute(any())).thenAnswer(call -> {
            TransactionCallback<?> callback = call.getArgument(0);
            return callback.doInTransaction(status);
        });
        doAnswer(call -> {
            java.util.function.Consumer<TransactionStatus> callback = call.getArgument(0);
            callback.accept(status);
            return null;
        }).when(tx).executeWithoutResult(any());
        return tx;
    }

    @Test void oneFailedRecipientDoesNotResendToAcceptedRecipient() throws Exception {
        NotificationOutboxRepository events = mock(NotificationOutboxRepository.class);
        NotificationDeliveryRepository deliveries = mock(NotificationDeliveryRepository.class);
        IncidentRepository incidents = mock(IncidentRepository.class);
        UserDeviceAccessRepository access = mock(UserDeviceAccessRepository.class);
        DeviceTokenRepository tokens = mock(DeviceTokenRepository.class);
        NotificationProvider provider = mock(NotificationProvider.class);
        NotificationOutboxRecord parent = new NotificationOutboxRecord("event-42", "real-01");
        IncidentRecord incident = new IncidentRecord(parent.eventId, parent.deviceId, "SOS", Instant.now());
        incident.simulated = false;
        DeviceTokenRecord phoneA = new DeviceTokenRecord("phone-a", 1L, "token-a", "hash-a");
        DeviceTokenRecord phoneB = new DeviceTokenRecord("phone-b", 2L, "token-b", "hash-b");
        UserDeviceAccess grantA = new UserDeviceAccess(1L, parent.deviceId, "OWNER");
        UserDeviceAccess grantB = new UserDeviceAccess(2L, parent.deviceId, "CAREGIVER");
        Map<String, NotificationDeliveryRecord> stored = new HashMap<>();
        when(events.findByState("PENDING")).thenReturn(List.of(parent));
        when(events.claimForMaterialization(anyString(), any())).thenAnswer(call -> {
            if (!"PENDING".equals(parent.state)) return 0;
            parent.state = "MATERIALIZING";
            return 1;
        });
        when(events.findById(parent.eventId)).thenReturn(Optional.of(parent));
        when(incidents.findByEventId(parent.eventId)).thenReturn(Optional.of(incident));
        when(access.findByDeviceIdAndRoleIn(eq(parent.deviceId), any())).thenReturn(List.of(grantA, grantB));
        when(access.findByUserIdAndDeviceId(1L, parent.deviceId)).thenReturn(Optional.of(grantA));
        when(access.findByUserIdAndDeviceId(2L, parent.deviceId)).thenReturn(Optional.of(grantB));
        when(tokens.findByUserIdAndEnabledTrue(1L)).thenReturn(List.of(phoneA));
        when(tokens.findByUserIdAndEnabledTrue(2L)).thenReturn(List.of(phoneB));
        when(tokens.findById("phone-a")).thenReturn(Optional.of(phoneA));
        when(tokens.findById("phone-b")).thenReturn(Optional.of(phoneB));
        when(deliveries.existsById(anyString())).thenAnswer(call -> stored.containsKey(call.getArgument(0)));
        when(deliveries.save(any())).thenAnswer(call -> {
            NotificationDeliveryRecord row = call.getArgument(0);
            stored.put(row.id, row);
            return row;
        });
        when(deliveries.findByStateIn(any())).thenAnswer(call -> stored.values().stream()
                .filter(row -> List.of("PENDING", "LEASED").contains(row.state)).toList());
        when(deliveries.claim(anyString(), anyString(), any(), any())).thenAnswer(call -> {
            NotificationDeliveryRecord row = stored.get(call.getArgument(0));
            if (!"PENDING".equals(row.state) || row.nextAttemptAt.isAfter(Instant.now())) return 0;
            row.state = "LEASED";
            row.leaseId = call.getArgument(1);
            row.leaseUntil = call.getArgument(3);
            row.attempts++;
            return 1;
        });
        when(deliveries.findById(anyString())).thenAnswer(call -> Optional.ofNullable(stored.get(call.getArgument(0))));
        when(deliveries.finish(anyString(), anyString(), anyString(), any(), any())).thenAnswer(call -> {
            NotificationDeliveryRecord row = stored.get(call.getArgument(0));
            if (!call.getArgument(1).equals(row.leaseId)) return 0;
            row.state = call.getArgument(2);
            row.nextAttemptAt = call.getArgument(3);
            row.leaseId = null;
            row.leaseUntil = null;
            return 1;
        });
        AtomicInteger phoneBCalls = new AtomicInteger();
        doAnswer(call -> {
            DeviceTokenRecord token = call.getArgument(1);
            if (token == phoneB && phoneBCalls.getAndIncrement() == 0) throw new IOException("temporary");
            return null;
        }).when(provider).accept(eq(incident), any());
        FcmOutboxWorker worker = new FcmOutboxWorker(events, deliveries, incidents, access, tokens,
                provider, immediateTransactions());

        worker.deliver();
        assertEquals("READY", parent.state);
        assertEquals("ACCEPTED_PROVIDER", stored.get("event-42|phone-a").state);
        NotificationDeliveryRecord retry = stored.get("event-42|phone-b");
        assertEquals("PENDING", retry.state);
        assertTrue(retry.nextAttemptAt.isAfter(Instant.now()));
        retry.nextAttemptAt = Instant.now().minusSeconds(1);
        worker.deliver();
        assertEquals("ACCEPTED_PROVIDER", retry.state);
        verify(provider, times(1)).accept(incident, phoneA);
        verify(provider, times(2)).accept(incident, phoneB);
    }

    @Test void simulatedIncidentCreatesNoPhoneDelivery() {
        NotificationOutboxRepository events = mock(NotificationOutboxRepository.class);
        NotificationDeliveryRepository deliveries = mock(NotificationDeliveryRepository.class);
        IncidentRepository incidents = mock(IncidentRepository.class);
        NotificationOutboxRecord parent = new NotificationOutboxRecord("sim-event", "sim-01");
        IncidentRecord incident = new IncidentRecord(parent.eventId, parent.deviceId, "SOS", Instant.now());
        incident.simulated = true;
        when(events.findByState("PENDING")).thenReturn(List.of(parent));
        when(events.claimForMaterialization(anyString(), any())).thenReturn(1);
        when(events.findById(parent.eventId)).thenReturn(Optional.of(parent));
        when(incidents.findByEventId(parent.eventId)).thenReturn(Optional.of(incident));
        FcmOutboxWorker worker = new FcmOutboxWorker(events, deliveries, incidents,
                mock(UserDeviceAccessRepository.class), mock(DeviceTokenRepository.class),
                mock(NotificationProvider.class), immediateTransactions());
        worker.deliver();
        assertEquals("SKIPPED_SIMULATION", parent.state);
        verify(deliveries, never()).save(any());
    }

    @Test void unregisteredTokenIsDisabledOnlyIfItsHashStillMatches() throws Exception {
        NotificationOutboxRepository events = mock(NotificationOutboxRepository.class);
        NotificationDeliveryRepository deliveries = mock(NotificationDeliveryRepository.class);
        IncidentRepository incidents = mock(IncidentRepository.class);
        UserDeviceAccessRepository access = mock(UserDeviceAccessRepository.class);
        DeviceTokenRepository tokens = mock(DeviceTokenRepository.class);
        NotificationProvider provider = mock(NotificationProvider.class);
        NotificationDeliveryRecord row = new NotificationDeliveryRecord("event-invalid", "real-01", "phone-old");
        IncidentRecord incident = new IncidentRecord(row.eventId, row.deviceId, "SOS", Instant.now());
        DeviceTokenRecord token = new DeviceTokenRecord(row.installationId, 1L, "old-token", "old-hash");
        when(deliveries.findByStateIn(any())).thenReturn(List.of(row));
        when(deliveries.claim(eq(row.id), anyString(), any(), any())).thenAnswer(call -> {
            row.state = "LEASED";
            row.leaseId = call.getArgument(1);
            row.attempts++;
            return 1;
        });
        when(deliveries.findById(row.id)).thenReturn(Optional.of(row));
        when(incidents.findByEventId(row.eventId)).thenReturn(Optional.of(incident));
        when(tokens.findById(row.installationId)).thenReturn(Optional.of(token));
        when(access.findByUserIdAndDeviceId(token.userId, row.deviceId))
                .thenReturn(Optional.of(new UserDeviceAccess(token.userId, row.deviceId, "OWNER")));
        doThrow(new InvalidNotificationTokenException(new IOException("unregistered")))
                .when(provider).accept(incident, token);
        when(deliveries.finish(eq(row.id), anyString(), eq("INVALID_TOKEN"), any(), any()))
                .thenAnswer(call -> { row.state = "INVALID_TOKEN"; return 1; });
        FcmOutboxWorker worker = new FcmOutboxWorker(events, deliveries, incidents, access, tokens,
                provider, immediateTransactions());

        worker.deliver();
        assertEquals("INVALID_TOKEN", row.state);
        verify(tokens).disableIfTokenMatches(eq("phone-old"), eq("old-hash"), any());
    }
}
