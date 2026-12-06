package vn.edu.ptit.smartcane.api;

import java.util.Map;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import vn.edu.ptit.smartcane.security.AuthPrincipal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import vn.edu.ptit.smartcane.model.DeviceCommandRecord;
import vn.edu.ptit.smartcane.model.IncidentAckRecord;
import vn.edu.ptit.smartcane.model.IncidentRecord;
import vn.edu.ptit.smartcane.repo.DeviceCommandRepository;
import vn.edu.ptit.smartcane.repo.IncidentAckRepository;
import vn.edu.ptit.smartcane.repo.IncidentRepository;

@RestController
@RequestMapping("/api/devices/{id}")
public class IncidentAckApi {
    private final IncidentRepository incidents;
    private final IncidentAckRepository acknowledgments;
    private final DeviceCommandRepository commands;
    private final boolean testAckEnabled;
    private final boolean securityEnabled;

    public IncidentAckApi(IncidentRepository incidents, IncidentAckRepository acknowledgments,
            DeviceCommandRepository commands, @Value("${smartcane.test-ack-enabled:false}") boolean testAckEnabled,
            @Value("${smartcane.security.enabled:false}") boolean securityEnabled) {
        this.incidents = incidents;
        this.acknowledgments = acknowledgments;
        this.commands = commands;
        this.testAckEnabled = testAckEnabled;
        this.securityEnabled = securityEnabled;
    }

    @PostMapping("/incidents/{eventId}/acknowledgments")
    @Transactional
    public Map<String, Object> acknowledge(@PathVariable String id, @PathVariable String eventId,
            Authentication authentication) {
        if (!securityEnabled && (!testAckEnabled || !id.endsWith("-sim-01")))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Caregiver authorization unavailable");
        IncidentRecord incident = incidents.findByEventId(eventId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Incident not found"));
        if (!incident.deviceId.equals(id)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Incident not found");
        if (!"SOS".equals(incident.type) && !"CANE_FALL_ALERT".equals(incident.type))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Event cannot be acknowledged");
        IncidentAckRecord ack = acknowledgments.findById(eventId).orElse(null);
        if (ack == null) {
            String commandId = "cmd-" + UUID.randomUUID();
            String actor = securityEnabled ? ((AuthPrincipal) authentication.getPrincipal()).login() : "TEST_OPERATOR";
            ack = acknowledgments.save(new IncidentAckRecord(eventId, id, actor, commandId));
            commands.save(new DeviceCommandRecord(commandId, id, eventId, "CAREGIVER_ACK"));
        }
        DeviceCommandRecord command = commands.findById(ack.commandId).orElseThrow();
        return Map.of("event_id", eventId, "caregiver_acknowledged_at", ack.acknowledgedAt,
                "command_id", ack.commandId, "command_state", command.state);
    }

    @GetMapping("/incidents/{eventId}")
    public Map<String, Object> incidentDetail(@PathVariable String id, @PathVariable String eventId) {
        IncidentRecord incident = incidents.findByEventId(eventId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Incident not found"));
        if (!incident.deviceId.equals(id)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Incident not found");
        IncidentAckRecord ack = acknowledgments.findById(eventId).orElse(null);
        java.util.Map<String, Object> response = new java.util.LinkedHashMap<>();
        response.put("event_id", eventId);
        response.put("device_id", id);
        response.put("type", incident.type);
        response.put("server_stored_at", incident.receivedAt);
        response.put("caregiver_acknowledged_at", ack == null ? null : ack.acknowledgedAt);
        response.put("command_id", ack == null ? null : ack.commandId);
        var commandOpt = ack == null ? java.util.Optional.<DeviceCommandRecord>empty() : commands.findById(ack.commandId);
        response.put("command_state", commandOpt.map(c -> c.state).orElse(null));
        response.put("voice_status", commandOpt.map(c -> c.voiceStatus).orElse(null));
        return response;
    }

    @GetMapping("/commands/{commandId}")
    public Map<String, Object> command(@PathVariable String id, @PathVariable String commandId) {
        DeviceCommandRecord command = commands.findById(commandId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Command not found"));
        if (!command.deviceId.equals(id)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Command not found");
        java.util.Map<String, Object> response = new java.util.LinkedHashMap<>();
        response.put("command_id", command.commandId);
        response.put("state", command.state);
        response.put("voice_status", command.voiceStatus);
        response.put("applied_at", command.appliedAt);
        return response;
    }
}
