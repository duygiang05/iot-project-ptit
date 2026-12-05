package vn.edu.ptit.smartcane.service;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import vn.edu.ptit.smartcane.model.DeviceTokenRecord;
import vn.edu.ptit.smartcane.model.IncidentRecord;
import vn.edu.ptit.smartcane.model.NotificationDeliveryRecord;
import vn.edu.ptit.smartcane.model.NotificationOutboxRecord;
import vn.edu.ptit.smartcane.repo.DeviceTokenRepository;
import vn.edu.ptit.smartcane.repo.IncidentRepository;
import vn.edu.ptit.smartcane.repo.NotificationDeliveryRepository;
import vn.edu.ptit.smartcane.repo.NotificationOutboxRepository;
import vn.edu.ptit.smartcane.repo.UserDeviceAccessRepository;

/** FCM accepts at least once; each installation has an independent durable retry and lease. */
@Service
@ConditionalOnProperty(name = "smartcane.notification.provider", havingValue = "fcm")
public class FcmOutboxWorker {
    private static final List<String> RECIPIENT_ROLES = List.of("OWNER", "CAREGIVER");
    private final NotificationOutboxRepository events;
    private final NotificationDeliveryRepository deliveries;
    private final IncidentRepository incidents;
    private final UserDeviceAccessRepository access;
    private final DeviceTokenRepository tokens;
    private final NotificationProvider provider;
    private final TransactionTemplate tx;

    public FcmOutboxWorker(NotificationOutboxRepository events, NotificationDeliveryRepository deliveries,
            IncidentRepository incidents, UserDeviceAccessRepository access, DeviceTokenRepository tokens,
            NotificationProvider provider, TransactionTemplate tx) {
        this.events = events;
        this.deliveries = deliveries;
        this.incidents = incidents;
        this.access = access;
        this.tokens = tokens;
        this.provider = provider;
        this.tx = tx;
    }

    @Scheduled(fixedDelay = 5000)
    public void deliver() {
        materializeRecipients();
        tx.executeWithoutResult(status -> deliveries.expireAtLimit(Instant.now()));
        for (NotificationDeliveryRecord candidate : deliveries.findByStateIn(List.of("PENDING", "LEASED"))) {
            Instant now = Instant.now();
            if ("PENDING".equals(candidate.state) && candidate.nextAttemptAt.isAfter(now)) continue;
            if ("LEASED".equals(candidate.state) && candidate.leaseUntil.isAfter(now)) continue;
            sendOne(candidate.id);
        }
    }

    private void materializeRecipients() {
        for (NotificationOutboxRecord candidate : events.findByState("PENDING")) {
            if (candidate.nextAttemptAt.isAfter(Instant.now())) continue;
            tx.executeWithoutResult(status -> {
                if (events.claimForMaterialization(candidate.eventId, Instant.now()) != 1) return;
                NotificationOutboxRecord row = events.findById(candidate.eventId).orElseThrow();
                IncidentRecord incident = incidents.findByEventId(row.eventId).orElse(null);
                row.channel = "FCM";
                if (incident == null) row.state = "FAILED";
                else if (Boolean.TRUE.equals(incident.simulated)) row.state = "SKIPPED_SIMULATION";
                else {
                    Set<String> seen = new HashSet<>();
                    for (var grant : access.findByDeviceIdAndRoleIn(row.deviceId, RECIPIENT_ROLES)) {
                        for (DeviceTokenRecord token : tokens.findByUserIdAndEnabledTrue(grant.userId)) {
                            if (seen.add(token.installationId)) {
                                NotificationDeliveryRecord delivery = new NotificationDeliveryRecord(
                                        row.eventId, row.deviceId, token.installationId);
                                if (!deliveries.existsById(delivery.id)) deliveries.save(delivery);
                            }
                        }
                    }
                    row.state = seen.isEmpty() ? "NO_RECIPIENT" : "READY";
                }
                row.updatedAt = Instant.now();
                events.save(row);
            });
        }
    }

    private void sendOne(String id) {
        String leaseId = UUID.randomUUID().toString();
        Instant now = Instant.now();
        NotificationDeliveryRecord row = tx.execute(status -> {
            if (deliveries.claim(id, leaseId, now, now.plusSeconds(45)) != 1) return null;
            return deliveries.findById(id).orElseThrow();
        });
        if (row == null) return;
        try {
            IncidentRecord incident = incidents.findByEventId(row.eventId).orElse(null);
            DeviceTokenRecord token = tokens.findById(row.installationId).orElse(null);
            if (incident == null) { finish(id, leaseId, "FAILED", now); return; }
            if (token == null || !Boolean.TRUE.equals(token.enabled)) {
                finish(id, leaseId, "SKIPPED_TOKEN", now); return;
            }
            boolean allowed = access.findByUserIdAndDeviceId(token.userId, row.deviceId)
                    .map(grant -> RECIPIENT_ROLES.contains(grant.role)).orElse(false);
            if (!allowed) { finish(id, leaseId, "SKIPPED_ACCESS", now); return; }
            String sentTokenHash = token.tokenHash;
            try {
                provider.accept(incident, token);
                finish(id, leaseId, "ACCEPTED_PROVIDER", Instant.now());
            } catch (InvalidNotificationTokenException ex) {
                tx.executeWithoutResult(status -> {
                    tokens.disableIfTokenMatches(row.installationId, sentTokenHash, Instant.now());
                    deliveries.finish(id, leaseId, "INVALID_TOKEN", Instant.now(), Instant.now());
                });
            }
        } catch (Exception ex) {
            String state = row.attempts >= 5 ? "FAILED" : "PENDING";
            Instant retry = Instant.now().plusSeconds(Math.min(60, 1L << row.attempts));
            finish(id, leaseId, state, retry);
        }
    }

    private void finish(String id, String leaseId, String state, Instant next) {
        tx.executeWithoutResult(status -> deliveries.finish(id, leaseId, state, next, Instant.now()));
    }
}
