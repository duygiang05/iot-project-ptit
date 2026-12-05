package vn.edu.ptit.smartcane.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.integration.mqtt.outbound.MqttPahoMessageHandler;
import org.springframework.integration.mqtt.support.MqttHeaders;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.ptit.smartcane.model.DeviceCommandRecord;
import vn.edu.ptit.smartcane.repo.DeviceCommandRepository;

@Service
public class CommandService {
    private static final Logger log = LoggerFactory.getLogger(CommandService.class);
    private final DeviceCommandRepository commands;
    private final MqttPahoMessageHandler mqtt;
    private final ObjectMapper json;

    public CommandService(DeviceCommandRepository commands, MqttPahoMessageHandler mqtt, ObjectMapper json) {
        this.commands = commands;
        this.mqtt = mqtt;
        this.json = json;
    }

    @Transactional
    public void processAck(String topic, String payload) {
        if (payload == null || payload.length() > 4096) throw new IllegalArgumentException("Invalid command ACK size");
        try {
            JsonNode node = json.readTree(payload);
            if (node == null || !node.isObject()) throw new IllegalArgumentException("Invalid command ACK");
            String deviceId = MessageService.stringRequired(node, "device_id");
            String commandId = MessageService.stringRequired(node, "command_id");
            if (!topic.equals("smartcane/" + deviceId + "/command-acks"))
                throw new IllegalArgumentException("Device/topic mismatch");
            DeviceCommandRecord command = commands.findById(commandId).orElseThrow(() ->
                    new IllegalArgumentException("Unknown command"));
            if (!command.deviceId.equals(deviceId) || !command.targetEventId.equals(MessageService.stringRequired(node, "target_event_id")))
                throw new IllegalArgumentException("Command target mismatch");
            String status = MessageService.stringRequired(node, "status");
            if (!status.equals("APPLIED") && !status.equals("REJECTED"))
                throw new IllegalArgumentException("Invalid command status");
            if (command.state.equals("APPLIED") || command.state.equals("REJECTED") || command.state.equals("EXPIRED")) return;
            if (Instant.now().isAfter(command.expiresAt)) {
                command.state = "EXPIRED";
            } else {
                command.state = status;
                command.voiceStatus = MessageService.optionalEnum(node, "voice_status",
                        java.util.Set.of("PLAYED", "QUEUED", "UNAVAILABLE", "SIMULATED"));
                command.appliedAt = Instant.now();
            }
            command.updatedAt = Instant.now();
            commands.save(command);
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalArgumentException("Malformed command ACK");
        }
    }

    @Scheduled(fixedDelay = 3000)
    @Transactional
    public void publishPending() {
        for (DeviceCommandRecord command : commands.findByStateIn(List.of("QUEUED", "PUBLISHED"))) {
            Instant now = Instant.now();
            if (now.isAfter(command.expiresAt) || command.attempts >= 10) {
                command.state = "EXPIRED";
            } else if (command.lastAttemptAt == null || command.lastAttemptAt.isBefore(now.minusSeconds(10))) {
                try {
                    String payload = json.writeValueAsString(Map.of("schema_version", 5,
                            "device_id", command.deviceId, "command_id", command.commandId,
                            "type", command.type, "target_event_id", command.targetEventId,
                            "issued_at", command.issuedAt.toString(), "expires_at", command.expiresAt.toString()));
                    mqtt.handleMessage(MessageBuilder.withPayload(payload)
                            .setHeader(MqttHeaders.TOPIC, "smartcane/" + command.deviceId + "/commands")
                            .setHeader(MqttHeaders.QOS, 1).build());
                    command.state = "PUBLISHED";
                    command.attempts++;
                    command.lastAttemptAt = now;
                } catch (Exception ex) {
                    log.warn("Command publish failed for command_id={} ({})", command.commandId, ex.getClass().getSimpleName());
                }
            }
            command.updatedAt = now;
            commands.save(command);
        }
    }
}
