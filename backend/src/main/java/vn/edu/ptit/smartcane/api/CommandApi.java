package vn.edu.ptit.smartcane.api;

import org.springframework.integration.mqtt.outbound.MqttPahoMessageHandler;
import org.springframework.integration.mqtt.support.MqttHeaders;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/devices")
@CrossOrigin(origins = {"http://localhost:5500", "http://127.0.0.1:5500"})
public class CommandApi {
    private final MqttPahoMessageHandler mqtt;

    public CommandApi(MqttPahoMessageHandler mqtt) {
        this.mqtt = mqtt;
    }

    @PostMapping("/{id}/commands/cancel-sos")
    public void cancelSos(@PathVariable String id) {
        if (!"cane-01".equals(id)) {
            throw new IllegalArgumentException("Unknown device: " + id);
        }
        mqtt.handleMessage(MessageBuilder.withPayload("CANCEL_SOS")
                .setHeader(MqttHeaders.TOPIC, "smartcane/" + id + "/commands")
                .setHeader(MqttHeaders.QOS, 1)
                .build());
    }
}
