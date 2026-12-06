package vn.edu.ptit.smartcane.api;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.integration.mqtt.outbound.MqttPahoMessageHandler;
import org.springframework.integration.mqtt.support.MqttHeaders;
import org.springframework.messaging.Message;
import org.springframework.web.server.ResponseStatusException;
import vn.edu.ptit.smartcane.model.IncidentRecord;
import vn.edu.ptit.smartcane.realtime.RealtimeHub;
import vn.edu.ptit.smartcane.repo.DeviceCommandRepository;
import vn.edu.ptit.smartcane.repo.IncidentAckRepository;
import vn.edu.ptit.smartcane.repo.IncidentRepository;

class CommandApiTest {

    private CommandApi newApi(MqttPahoMessageHandler mqtt, IncidentRepository incidents, RealtimeHub hub) {
        return new CommandApi(mqtt, new ObjectMapper(), incidents,
                mock(IncidentAckRepository.class), mock(DeviceCommandRepository.class),
                mock(ApplicationEventPublisher.class), hub);
    }

    @Test
    void findCanePublishesJsonCommand() {
        MqttPahoMessageHandler mqtt = mock(MqttPahoMessageHandler.class);
        CommandApi api = newApi(mqtt, mock(IncidentRepository.class), mock(RealtimeHub.class));

        Map<String, Object> res = api.findCane("cane-01", new CommandApi.FindCaneRequest(12));
        assertEquals("sent", res.get("status"));
        assertEquals(12, res.get("duration_s"));

        ArgumentCaptor<Message<?>> cap = ArgumentCaptor.forClass(Message.class);
        verify(mqtt).handleMessage(cap.capture());
        assertEquals("smartcane/cane-01/commands", cap.getValue().getHeaders().get(MqttHeaders.TOPIC));
        assertTrue(String.valueOf(cap.getValue().getPayload()).contains("\"type\":\"FIND_CANE\""));
    }

    @Test
    void setModeValidatesAndPublishes() {
        MqttPahoMessageHandler mqtt = mock(MqttPahoMessageHandler.class);
        CommandApi api = newApi(mqtt, mock(IncidentRepository.class), mock(RealtimeHub.class));

        Map<String, Object> res = api.setMode("cane-01", new CommandApi.ModeRequest("silent"));
        assertEquals("SILENT", res.get("mode"));
        verify(mqtt).handleMessage(any());

        assertThrows(ResponseStatusException.class,
                () -> api.setMode("cane-01", new CommandApi.ModeRequest("INVALID")));
    }

    @Test
    void setLedValidatesAndPublishes() {
        MqttPahoMessageHandler mqtt = mock(MqttPahoMessageHandler.class);
        CommandApi api = newApi(mqtt, mock(IncidentRepository.class), mock(RealtimeHub.class));

        Map<String, Object> res = api.setLed("cane-01", new CommandApi.LedRequest("on"));
        assertEquals("ON", res.get("led"));
        verify(mqtt).handleMessage(any());
    }

    @Test
    void reassureBroadcastsAndPublishesCaregiverAck() {
        MqttPahoMessageHandler mqtt = mock(MqttPahoMessageHandler.class);
        IncidentRepository incidents = mock(IncidentRepository.class);
        when(incidents.findByDeviceIdOrderByReceivedAtDesc(eq("cane-01"), any())).thenReturn(List.of());
        RealtimeHub hub = mock(RealtimeHub.class);
        CommandApi api = newApi(mqtt, incidents, hub);

        Map<String, Object> res = api.reassure("cane-01", null);
        assertEquals("sent", res.get("status"));
        verify(mqtt).handleMessage(any());
        verify(hub).broadcast(eq("cane-01"), eq("reassurance"), any());
    }

    @Test
    void triggerVoiceSosStoresIncident() {
        IncidentRepository incidents = mock(IncidentRepository.class);
        CommandApi api = newApi(mock(MqttPahoMessageHandler.class), incidents, mock(RealtimeHub.class));

        Map<String, Object> res = api.triggerVoiceSos("cane-01", new CommandApi.TriggerSosRequest(20.98, 105.78));
        assertEquals("created", res.get("status"));
        verify(incidents).save(any(IncidentRecord.class));
    }
}
