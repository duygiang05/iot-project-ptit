package vn.edu.ptit.smartcane.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.integration.mqtt.outbound.MqttPahoMessageHandler;
import org.springframework.integration.mqtt.support.MqttHeaders;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import vn.edu.ptit.smartcane.model.DeviceCommandRecord;
import vn.edu.ptit.smartcane.model.IncidentAckRecord;
import vn.edu.ptit.smartcane.model.IncidentRecord;
import vn.edu.ptit.smartcane.realtime.RealtimeHub;
import vn.edu.ptit.smartcane.realtime.RealtimeSaved;
import vn.edu.ptit.smartcane.repo.DeviceCommandRepository;
import vn.edu.ptit.smartcane.repo.IncidentAckRepository;
import vn.edu.ptit.smartcane.repo.IncidentRepository;

@RestController
@RequestMapping("/api/devices")
public class CommandApi {
    private static final String DEVICE_ID_REGEX = "[A-Za-z0-9_-]{1,64}";
    private static final Set<String> VALID_MODES = Set.of("OUTDOOR", "INDOOR", "SILENT");
    private static final Set<String> VALID_LEDS = Set.of("AUTO", "ON", "OFF");

    private final MqttPahoMessageHandler mqtt;
    private final ObjectMapper json;
    private final IncidentRepository incidents;
    private final IncidentAckRepository acknowledgments;
    private final DeviceCommandRepository commands;
    private final ApplicationEventPublisher publisher;
    private final RealtimeHub realtimeHub;

    public CommandApi(
            MqttPahoMessageHandler mqtt,
            ObjectMapper json,
            IncidentRepository incidents,
            IncidentAckRepository acknowledgments,
            DeviceCommandRepository commands,
            ApplicationEventPublisher publisher,
            RealtimeHub realtimeHub) {
        this.mqtt = mqtt;
        this.json = json;
        this.incidents = incidents;
        this.acknowledgments = acknowledgments;
        this.commands = commands;
        this.publisher = publisher;
        this.realtimeHub = realtimeHub;
    }

    public record FindCaneRequest(Integer duration_s) {}
    public record ModeRequest(String mode) {}
    public record LedRequest(String led) {}
    public record ReassureRequest(String event_id) {}
    public record TriggerSosRequest(Double latitude, Double longitude) {}

    private void validateDeviceId(String id) {
        if (id == null || !id.matches(DEVICE_ID_REGEX)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid device id");
        }
    }

    private void publishMqtt(String id, String payload) {
        mqtt.handleMessage(MessageBuilder.withPayload(payload)
                .setHeader(MqttHeaders.TOPIC, "smartcane/" + id + "/commands")
                .setHeader(MqttHeaders.QOS, 1)
                .build());
    }

    private String toJson(Map<String, Object> body) {
        try {
            return json.writeValueAsString(body);
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Serialization failed");
        }
    }

    @PostMapping("/{id}/commands/cancel-sos")
    public Map<String, Object> cancelSos(@PathVariable String id) {
        validateDeviceId(id);
        // Raw string "CANCEL_SOS" works on both V4 and Dual firmware.
        publishMqtt(id, "CANCEL_SOS");
        realtimeHub.broadcast(id, "command", Map.of(
                "device_id", id,
                "type", "CANCEL_SOS",
                "sent_at", Instant.now().toString()));
        return Map.of("status", "sent", "device_id", id, "type", "CANCEL_SOS");
    }

    @PostMapping("/{id}/commands/find-cane")
    public Map<String, Object> findCane(
            @PathVariable String id,
            @RequestBody(required = false) FindCaneRequest req) {
        validateDeviceId(id);
        int duration = (req != null && req.duration_s() != null)
                ? Math.max(3, Math.min(30, req.duration_s())) : 10;
        String commandId = "cmd-" + UUID.randomUUID();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("schema_version", 5);
        payload.put("device_id", id);
        payload.put("command_id", commandId);
        payload.put("type", "FIND_CANE");
        payload.put("duration_s", duration);
        publishMqtt(id, toJson(payload));
        realtimeHub.broadcast(id, "command", Map.of(
                "device_id", id, "type", "FIND_CANE", "duration_s", duration,
                "sent_at", Instant.now().toString()));
        return Map.of("status", "sent", "device_id", id, "command_id", commandId,
                "type", "FIND_CANE", "duration_s", duration);
    }

    @PostMapping("/{id}/commands/mode")
    public Map<String, Object> setMode(
            @PathVariable String id,
            @RequestBody ModeRequest req) {
        validateDeviceId(id);
        String mode = (req == null || req.mode() == null) ? "" : req.mode().trim().toUpperCase(Locale.ROOT);
        if (!VALID_MODES.contains(mode)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mode must be OUTDOOR, INDOOR, or SILENT");
        }
        String commandId = "cmd-" + UUID.randomUUID();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("schema_version", 5);
        payload.put("device_id", id);
        payload.put("command_id", commandId);
        payload.put("type", "SET_MODE");
        payload.put("mode", mode);
        publishMqtt(id, toJson(payload));
        realtimeHub.broadcast(id, "command", Map.of(
                "device_id", id, "type", "SET_MODE", "mode", mode,
                "sent_at", Instant.now().toString()));
        return Map.of("status", "sent", "device_id", id, "command_id", commandId, "mode", mode);
    }

    @PostMapping("/{id}/commands/led")
    public Map<String, Object> setLed(
            @PathVariable String id,
            @RequestBody LedRequest req) {
        validateDeviceId(id);
        String led = (req == null || req.led() == null) ? "" : req.led().trim().toUpperCase(Locale.ROOT);
        if (!VALID_LEDS.contains(led)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "LED must be AUTO, ON, or OFF");
        }
        String commandId = "cmd-" + UUID.randomUUID();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("schema_version", 5);
        payload.put("device_id", id);
        payload.put("command_id", commandId);
        payload.put("type", "SET_LED");
        payload.put("led", led);
        publishMqtt(id, toJson(payload));
        realtimeHub.broadcast(id, "command", Map.of(
                "device_id", id, "type", "SET_LED", "led", led,
                "sent_at", Instant.now().toString()));
        return Map.of("status", "sent", "device_id", id, "command_id", commandId, "led", led);
    }

    @PostMapping("/{id}/commands/reassure")
    @Transactional
    public Map<String, Object> reassure(
            @PathVariable String id,
            @RequestBody(required = false) ReassureRequest req) {
        validateDeviceId(id);
        String eventId = (req != null && req.event_id() != null && !req.event_id().isBlank())
                ? req.event_id().trim()
                : incidents.findByDeviceIdOrderByReceivedAtDesc(id, org.springframework.data.domain.PageRequest.of(0, 1))
                        .stream().findFirst().map(e -> e.eventId).orElse("sos-" + UUID.randomUUID());

        String commandId = "cmd-" + UUID.randomUUID();
        Instant now = Instant.now();
        if (incidents.existsByEventId(eventId) && !acknowledgments.existsById(eventId)) {
            acknowledgments.save(new IncidentAckRecord(eventId, id, "CAREGIVER", commandId));
            commands.save(new DeviceCommandRecord(commandId, id, eventId, "CAREGIVER_ACK"));
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("schema_version", 5);
        payload.put("device_id", id);
        payload.put("command_id", commandId);
        payload.put("target_event_id", eventId);
        payload.put("type", "CAREGIVER_ACK");
        payload.put("issued_at", now.toString());
        payload.put("expires_at", now.plusSeconds(120).toString());
        publishMqtt(id, toJson(payload));

        // Notify connected voice-companion app immediately so blind user hears reassurance!
        realtimeHub.broadcast(id, "reassurance", Map.of(
                "device_id", id,
                "event_id", eventId,
                "command_id", commandId,
                "acknowledged_at", now.toString()));

        return Map.of("status", "sent", "device_id", id, "event_id", eventId,
                "command_id", commandId, "acknowledged_at", now.toString());
    }

    @PostMapping("/{id}/commands/trigger-sos")
    @Transactional
    public Map<String, Object> triggerVoiceSos(
            @PathVariable String id,
            @RequestBody(required = false) TriggerSosRequest req) {
        validateDeviceId(id);
        String eventId = "voice-sos-" + UUID.randomUUID();
        Instant now = Instant.now();
        IncidentRecord incident = new IncidentRecord(eventId, id, "SOS", now);
        incident.schemaVersion = 5;
        incident.simulated = false;
        if (req != null && req.latitude() != null && req.longitude() != null
                && Double.isFinite(req.latitude()) && Double.isFinite(req.longitude())) {
            incident.latitude = req.latitude();
            incident.longitude = req.longitude();
            incident.gpsValid = true;
            incident.locationSource = "GNSS";
            incident.locationTimestamp = now;
        } else {
            incident.gpsValid = false;
            incident.locationSource = "NONE";
        }
        incidents.save(incident);
        publisher.publishEvent(new RealtimeSaved(id, "incident", incident));
        return Map.of("status", "created", "event_id", eventId, "device_id", id, "received_at", now.toString());
    }
}
