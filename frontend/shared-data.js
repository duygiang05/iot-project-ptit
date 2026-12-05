// Shared V4/V5 field mapping for the existing web dashboard and Capacitor shell.
(function (global) {
  const field = (row, camel, snake) => row[camel] !== undefined ? row[camel] : row[snake];
  function telemetry(row) {
    return {
      deviceId: field(row, 'deviceId', 'device_id'),
      distanceCm: field(row, 'distanceCm', 'distance_cm'),
      downDistanceCm: field(row, 'downDistanceCm', 'distance_down_cm'),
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
