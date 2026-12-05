package vn.edu.ptit.smartcane.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Pageable;
import org.springframework.context.ApplicationEventPublisher;
import vn.edu.ptit.smartcane.model.IncidentRecord;
import vn.edu.ptit.smartcane.model.TelemetryRecord;
import vn.edu.ptit.smartcane.realtime.RealtimeSaved;
import vn.edu.ptit.smartcane.repo.IncidentRepository;
import vn.edu.ptit.smartcane.repo.TelemetryRepository;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class MessageServiceTest {
  TelemetryRepository telemetry;
  IncidentRepository incidents;
  ApplicationEventPublisher publisher;
  MessageService service;

  @BeforeEach void setup() {
    telemetry = mock(TelemetryRepository.class);
    incidents = mock(IncidentRepository.class);
    publisher = mock(ApplicationEventPublisher.class);
    service = new MessageService(
        telemetry,
        incidents,
        new ObjectMapper(),
        publisher
    );
  }

  @Test void validTelemetryIsPersisted() {
    service.process("smartcane/cane-01/telemetry", """
        {"device_id":"cane-01","distance_cm":43.5,"distance_down_cm":18.2,"gps_valid":false,
         "water_detected":false,"light_level":1200,"led_on":true,"battery_voltage":null}
        """);
    var capture = ArgumentCaptor.forClass(TelemetryRecord.class);
    verify(telemetry).save(capture.capture());
    assertEquals("cane-01", capture.getValue().deviceId);
    assertEquals(43.5, capture.getValue().distanceCm);
    assertEquals(18.2, capture.getValue().downDistanceCm);
    assertNull(capture.getValue().batteryVoltage);

    var eventCapture = ArgumentCaptor.forClass(RealtimeSaved.class);
    verify(publisher).publishEvent(eventCapture.capture());
    assertEquals("cane-01", eventCapture.getValue().deviceId());
    assertEquals("telemetry", eventCapture.getValue().type());
  }

  @Test void firmwareTelemetryRetainsTiltAndSafetyFields() {
    service.process("smartcane/cane-01/telemetry", """
        {"device_id":"cane-01","tilt_angle":72.5,"water_adc":1740,
         "motor_on":true,"fall_warning":true,"fall_warning_remaining_ms":9500,
         "sos_active":false}
        """);
    var capture = ArgumentCaptor.forClass(TelemetryRecord.class);
    verify(telemetry).save(capture.capture());
    var record = capture.getValue();
    assertEquals(72.5, record.tiltAngle);
    assertEquals(1740, record.waterAdc);
    assertTrue(record.motorOn);
    assertTrue(record.fallWarning);
    assertEquals(9500L, record.fallWarningRemainingMs);
    assertFalse(record.sosActive);
  }

  @Test void pitchOnlyTelemetryStillDisplaysTilt() {
    service.process("smartcane/cane-01/telemetry", """
        {"device_id":"cane-01","pitch":-35.0}
        """);
    var capture = ArgumentCaptor.forClass(TelemetryRecord.class);
    verify(telemetry).save(capture.capture());
    assertEquals(-35.0, capture.getValue().pitch);
    assertEquals(35.0, capture.getValue().tiltAngle);
  }

  @Test void telemetryWithNullDistanceAndNullWaterIsPersisted() {
    service.process("smartcane/cane-01/telemetry", """
        {"device_id":"cane-01","distance_cm":null,"latitude":null,"longitude":null,
         "gps_valid":false,"water_detected":null,"light_level":1,"led_on":true,"battery_voltage":null}
        """);
    var capture = ArgumentCaptor.forClass(TelemetryRecord.class);
    verify(telemetry).save(capture.capture());
    assertEquals("cane-01", capture.getValue().deviceId);
    assertNull(capture.getValue().distanceCm);
    assertNull(capture.getValue().waterDetected);
    assertEquals(1, capture.getValue().lightLevel);
    assertTrue(capture.getValue().ledOn);
  }

  @Test void wrongDeviceTopicRejected() {
    assertThrows(IllegalArgumentException.class, () ->
        service.process("smartcane/other/telemetry", "{\"device_id\":\"cane-01\"}"));
    verifyNoInteractions(telemetry);
  }

  @Test void malformedJsonRejected() {
    assertThrows(IllegalArgumentException.class, () ->
        service.process("smartcane/cane-01/telemetry", "{no-json"));
    verifyNoInteractions(telemetry);
  }

  @Test void badGpsCannotBeStored() {
    assertThrows(IllegalArgumentException.class, () ->
        service.process("smartcane/cane-01/telemetry", "{\"device_id\":\"cane-01\",\"gps_valid\":true}"));
    verifyNoInteractions(telemetry);
  }

  @Test void validSosIsStored() {
    service.process("smartcane/cane-01/events", """
        {"event_id":"cane-01-1","device_id":"cane-01","type":"SOS","gps_valid":false}
        """);
    var capture = ArgumentCaptor.forClass(IncidentRecord.class);
    verify(incidents).save(capture.capture());
    assertEquals("SOS", capture.getValue().type);
    assertEquals("cane-01-1", capture.getValue().eventId);

    var eventCapture = ArgumentCaptor.forClass(RealtimeSaved.class);
    verify(publisher).publishEvent(eventCapture.capture());
    assertEquals("cane-01", eventCapture.getValue().deviceId());
    assertEquals("incident", eventCapture.getValue().type());
  }

  @Test void validCaneFallAlertIsStored() {
    service.process("smartcane/cane-01/events", """
        {"event_id":"cane-01-fall-1","device_id":"cane-01","type":"CANE_FALL_ALERT","gps_valid":false}
        """);
    var capture = ArgumentCaptor.forClass(IncidentRecord.class);
    verify(incidents).save(capture.capture());
    assertEquals("CANE_FALL_ALERT", capture.getValue().type);
    assertEquals("cane-01-fall-1", capture.getValue().eventId);
  }

  @Test void validCancelIsStored() {
    service.process("smartcane/cane-01/events", """
        {"event_id":"cane-01-cancel-1","device_id":"cane-01","type":"CANCEL","gps_valid":false}
        """);
    var capture = ArgumentCaptor.forClass(IncidentRecord.class);
    verify(incidents).save(capture.capture());
    assertEquals("CANCEL", capture.getValue().type);
    assertEquals("cane-01-cancel-1", capture.getValue().eventId);
  }

  @Test void duplicatedEventIsIgnored() {
    when(incidents.existsByEventId("evt-1")).thenReturn(true);
    service.process("smartcane/cane-01/events", """
        {"device_id":"cane-01","event_id":"evt-1","type":"SOS"}
        """);
    verify(incidents, never()).save(any());
  }

  @Test void unknownEventTypeRejected() {
    assertThrows(IllegalArgumentException.class, () ->
        service.process("smartcane/cane-01/events", """
            {"device_id":"cane-01","event_id":"evt-3","type":"USER_FALL"}
            """));
  }

  @Test void v5TelemetryWithNoFixAndNoBatteryIsStored() {
    service.process("smartcane/cane-connect-sim-01/telemetry", """
        {"schema_version":5,"device_id":"cane-connect-sim-01","simulated":true,
         "boot_id":"sim-boot-001","seq":1,"gps_valid":false,"location_source":"NONE",
         "latitude":null,"longitude":null,"battery_percent":null,"network_type":"WIFI",
         "voice_state":"UNAVAILABLE"}
        """);
    var capture = ArgumentCaptor.forClass(TelemetryRecord.class);
    verify(telemetry).save(capture.capture());
    assertEquals("NONE", capture.getValue().locationSource);
    assertNull(capture.getValue().batteryPercent);
    assertEquals(1L, capture.getValue().seq);
  }

  @Test void duplicateOrDelayedSequenceFromSameBootDoesNotReplaceCurrentState() {
    TelemetryRecord previous = new TelemetryRecord("cane-connect-sim-01", java.time.Instant.now());
    previous.bootId = "sim-boot-001";
    previous.seq = 8L;
    when(telemetry.findByDeviceIdAndBootIdAndSeqIsNotNullOrderBySeqDesc(
        eq("cane-connect-sim-01"), eq("sim-boot-001"), any(Pageable.class)))
        .thenReturn(java.util.List.of(previous));
    service.process("smartcane/cane-connect-sim-01/telemetry", """
        {"schema_version":5,"device_id":"cane-connect-sim-01","boot_id":"sim-boot-001",
         "seq":7,"gps_valid":true,"location_source":"GNSS",
         "latitude":10.8,"longitude":106.7}
        """);
    service.process("smartcane/cane-connect-sim-01/telemetry", """
        {"schema_version":5,"device_id":"cane-connect-sim-01","boot_id":"sim-boot-001",
         "seq":8,"gps_valid":true,"location_source":"GNSS",
         "latitude":10.9,"longitude":106.8}
        """);
    verify(telemetry, never()).save(any());
    verify(publisher, never()).publishEvent(any());
  }

  @Test void v5WifiNeedsLocationTimestamp() {
    assertThrows(IllegalArgumentException.class, () -> service.process(
        "smartcane/cane-connect-sim-01/telemetry", """
        {"schema_version":5,"device_id":"cane-connect-sim-01","gps_valid":false,
         "location_source":"WIFI","latitude":10.8,"longitude":106.7}
        """));
    verifyNoInteractions(telemetry);
  }

  @Test void adcMustBeInteger() {
    assertThrows(IllegalArgumentException.class, () -> service.process(
        "smartcane/cane-01/telemetry", """
        {"device_id":"cane-01","water_adc":12.5}
        """));
    verifyNoInteractions(telemetry);
  }

  @Test void emptyAndLargePayloadsRejected() {
    assertThrows(IllegalArgumentException.class, () -> service.process("smartcane/cane-01/telemetry", ""));
    assertThrows(IllegalArgumentException.class, () -> service.process("smartcane/cane-01/telemetry", "x".repeat(16385)));
    verifyNoInteractions(telemetry);
  }
}
