package vn.edu.ptit.smartcane.service;

import java.time.Instant;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import vn.edu.ptit.smartcane.model.IncidentRecord;
import vn.edu.ptit.smartcane.model.NotificationOutboxRecord;
import vn.edu.ptit.smartcane.repo.NotificationOutboxRepository;
import vn.edu.ptit.smartcane.repo.IncidentRepository;
import vn.edu.ptit.smartcane.realtime.RealtimeSaved;

@Service
public class NotificationOutboxService {
    private final NotificationOutboxRepository repository;
    private final IncidentRepository incidents;
    private final NotificationProvider provider;
    public NotificationOutboxService(NotificationOutboxRepository repository, IncidentRepository incidents,
            NotificationProvider provider) {
        this.repository = repository;
        this.incidents = incidents;
        this.provider = provider;
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onIncident(RealtimeSaved event) {
        if (!"incident".equals(event.type()) || !(event.data() instanceof IncidentRecord incident)) return;
        if (!"SOS".equals(incident.type) && !"CANE_FALL_ALERT".equals(incident.type)
                && !"GEOFENCE_ALERT".equals(incident.type)) return;
        if (!repository.existsById(incident.eventId))
            repository.save(new NotificationOutboxRecord(incident.eventId, incident.deviceId));
    }

    @Scheduled(fixedDelay = 5000)
    @Transactional
    public void deliver() {
        // FCM uses a separate durable row and lease for each installation.
        if (!"FAKE".equals(provider.channel())) return;
        for (NotificationOutboxRecord row : repository.findByState("PENDING")) {
            if (row.nextAttemptAt.isAfter(Instant.now())) continue;
            IncidentRecord incident = incidents.findByEventId(row.eventId).orElse(null);
            if (incident == null) { row.state = "FAILED"; repository.save(row); continue; }
            row.channel = provider.channel();
            row.attempts++;
            try {
                provider.accept(incident, null);
                row.state = "ACCEPTED_FAKE";
            } catch (Exception ex) {
                row.state = row.attempts >= 5 ? "FAILED" : "PENDING";
                row.nextAttemptAt = Instant.now().plusSeconds(Math.min(60, 1L << row.attempts));
            }
            row.updatedAt = Instant.now();
            repository.save(row);
        }
    }
}
