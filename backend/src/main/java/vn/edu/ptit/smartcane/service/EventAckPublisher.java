package vn.edu.ptit.smartcane.service;

import java.time.Instant;
import java.util.Map;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.integration.mqtt.outbound.MqttPahoMessageHandler;
import org.springframework.integration.mqtt.support.MqttHeaders;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class EventAckPublisher {
    private static final Logger log = LoggerFactory.getLogger(EventAckPublisher.class);
    private final MqttPahoMessageHandler mqtt;
    private final ObjectMapper json;

    public EventAckPublisher(MqttPahoMessageHandler mqtt, ObjectMapper json) {
        this.mqtt = mqtt;
        this.json = json;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onStored(EventStored event) {
        try {
            String payload = json.writeValueAsString(Map.of("schema_version", 5,
                    "device_id", event.deviceId(), "event_id", event.eventId(),
                    "status", "STORED", "server_timestamp", Instant.now().toString()));
            mqtt.handleMessage(MessageBuilder.withPayload(payload)
                    .setHeader(MqttHeaders.TOPIC, "smartcane/" + event.deviceId() + "/event-acks")
                    .setHeader(MqttHeaders.QOS, 1).build());
        } catch (Exception ex) {
            log.warn("event ACK publish failed for event_id={} ({})", event.eventId(), ex.getClass().getSimpleName());
        }
    }
}
