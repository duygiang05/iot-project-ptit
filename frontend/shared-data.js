// Shared V4/V5 field mapping for the existing web dashboard and Capacitor shell.
(function (global) {
  const field = (row, camel, snake) => row[camel] !== undefined ? row[camel] : row[snake];
  function telemetry(row) {
    return {
      deviceId: field(row, 'deviceId', 'device_id'),
      distanceCm: field(row, 'distanceCm', 'distance_cm'),
      downDistanceCm: field(row, 'downDistanceCm', 'distance_down_cm'),
      tiltAngle: field(row, 'tiltAngle', 'tilt_angle'),
      fallWarning: field(row, 'fallWarning', 'fall_warning'),
      fallWarningRemainingMs: field(row, 'fallWarningRemainingMs', 'fall_warning_remaining_ms'),
      lightLevel: field(row, 'lightLevel', 'light_level'),
      ledOn: field(row, 'ledOn', 'led_on'),
      motorOn: field(row, 'motorOn', 'motor_on'),
      caneMode: field(row, 'caneMode', 'cane_mode'),
      ledMode: field(row, 'ledMode', 'led_mode'),
      waterDetected: field(row, 'waterDetected', 'water_detected'),
      sosActive: field(row, 'sosActive', 'sos_active'),
      gpsValid: field(row, 'gpsValid', 'gps_valid'),
      locationSource: field(row, 'locationSource', 'location_source') || 'NONE',
      batteryVoltage: field(row, 'batteryVoltage', 'battery_voltage'),
      batteryPercent: field(row, 'batteryPercent', 'battery_percent'),
      networkType: field(row, 'networkType', 'network_type') || 'UNKNOWN',
      receivedAt: field(row, 'receivedAt', 'timestamp')
    };
  }
  global.SmartCaneShared = { field, telemetry };
})(typeof window === 'undefined' ? globalThis : window);
