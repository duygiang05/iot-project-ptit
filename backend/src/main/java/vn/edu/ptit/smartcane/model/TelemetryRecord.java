package vn.edu.ptit.smartcane.model;
import jakarta.persistence.*;
import java.time.Instant;
@Entity @Table(name="telemetry", indexes={
    @Index(name="idx_telemetry_device_received",columnList="deviceId,receivedAt"),
    @Index(name="idx_telemetry_device_boot_seq",columnList="deviceId,bootId,seq")
})
public class TelemetryRecord {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @Column(nullable=false) public String deviceId;
 @Column(nullable=false) public Instant receivedAt;
 public Instant deviceTimestamp;
 public Double distanceCm, downDistanceCm, pitch, tiltAngle, latitude, longitude, batteryVoltage;
 public Boolean gpsValid, waterDetected, ledOn, motorOn, fallWarning, sosActive;
 public Integer lightLevel, waterAdc;
 public Long fallWarningRemainingMs;
 public Integer schemaVersion, gpsSatellites, batteryPercent;
 public Long seq, gpsFixAgeMs;
 public String bootId, locationSource, networkType, voiceState;
 public String caneMode, ledMode;
 public Boolean findActive, reassuranceActive;
 public Instant locationTimestamp;
 public Double gpsHdop, locationAccuracyM;
 public Boolean simulated;
 protected TelemetryRecord() {}
 public TelemetryRecord(String d,Instant r){deviceId=d;receivedAt=r;}
}
