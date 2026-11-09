#pragma once

// Shared telemetry structure for real sensor data
struct TelemetryData {
  float distanceCm = -1.0f;     // -1 indicates invalid measurement or timeout
  float downDistanceCm = -1.0f; // -1 indicates invalid measurement or timeout
  float tiltAngle = 0.0f;        // MPU6050 tilt relative to upright axis
  bool gpsValid = false;
  bool waterDetected = false;
  bool hasWaterDetected = false; // whether water detection is calibrated
  int waterAdc = 0;
  int lightLevel = 0; // LDR DO: 0 or 1
  bool ledOn = false;
};
