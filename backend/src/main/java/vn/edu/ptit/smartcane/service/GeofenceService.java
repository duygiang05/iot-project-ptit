package vn.edu.ptit.smartcane.service;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import vn.edu.ptit.smartcane.model.GeofenceRecord;
import vn.edu.ptit.smartcane.model.IncidentRecord;
import vn.edu.ptit.smartcane.model.TelemetryRecord;
import vn.edu.ptit.smartcane.repo.GeofenceRepository;
import vn.edu.ptit.smartcane.repo.IncidentRepository;
import vn.edu.ptit.smartcane.realtime.RealtimeSaved;

@Service
public class GeofenceService {
    private final GeofenceRepository fences;
    private final IncidentRepository incidents;
    private final ApplicationEventPublisher publisher;
    private final TransactionTemplate transaction;

    public GeofenceService(GeofenceRepository fences, IncidentRepository incidents,
            ApplicationEventPublisher publisher, PlatformTransactionManager manager) {
        this.fences = fences;
        this.incidents = incidents;
        this.publisher = publisher;
        this.transaction = new TransactionTemplate(manager);
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onTelemetry(RealtimeSaved event) {
        if ("telemetry".equals(event.type()) && event.data() instanceof TelemetryRecord row)
            transaction.executeWithoutResult(status -> evaluate(row));
    }

    public void evaluate(TelemetryRecord row) {
        GeofenceRecord fence = fences.findById(row.deviceId).orElse(null);
        if (fence == null || !Boolean.TRUE.equals(fence.enabled) || row.latitude == null || row.longitude == null)
            return;
        if (!"GNSS".equals(row.locationSource) && !"WIFI".equals(row.locationSource)
                && !"PHONE_GPS".equals(row.locationSource)) return;
        Instant measuredAt = row.locationTimestamp != null ? row.locationTimestamp : row.deviceTimestamp != null
                ? row.deviceTimestamp : row.receivedAt;
        if (measuredAt == null || measuredAt.isAfter(Instant.now().plusSeconds(10)) ||
                measuredAt.isBefore(Instant.now().minusSeconds(30)) ||
                fence.lastLocationTimestamp != null && !measuredAt.isAfter(fence.lastLocationTimestamp)) return;
        fence.lastLocationTimestamp = measuredAt;
        double distance = GeofenceMath.distanceMeters(fence.centerLat, fence.centerLon, row.latitude, row.longitude);
        String result = GeofenceMath.classify(distance, fence.radiusM, row.locationAccuracyM, 10.0);
        if ("UNKNOWN".equals(result)) {
            // An uncertain boundary fix must not erase an already confirmed state.
            if (!"INSIDE".equals(fence.state) && !"OUTSIDE".equals(fence.state))
                fence.state = "UNKNOWN";
            fence.pendingSince = null;
        } else if (!result.equals(fence.state)) {
            String pendingState = "PENDING_" + ("OUTSIDE".equals(result) ? "EXIT" : "ENTER");
            if (!pendingState.equals(fence.state)) {
                fence.state = pendingState;
                fence.pendingSince = measuredAt;
            } else if (fence.pendingSince != null && Duration.between(fence.pendingSince, measuredAt).toSeconds() >= 5) {
                fence.state = result;
                fence.pendingSince = null;
                fence.lastTransitionAt = measuredAt;
                if ("OUTSIDE".equals(result)) {
                    IncidentRecord incident = new IncidentRecord("geo-" + UUID.randomUUID(), row.deviceId,
                            "GEOFENCE_ALERT", Instant.now());
                    incident.latitude = row.latitude;
                    incident.longitude = row.longitude;
                    incident.locationSource = row.locationSource;
                    incident.locationTimestamp = measuredAt;
                    incident.simulated = row.simulated;
                    incidents.save(incident);
                    publisher.publishEvent(new RealtimeSaved(row.deviceId, "incident", incident));
                }
            }
        }
        fences.save(fence);
    }
}
