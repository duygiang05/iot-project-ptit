#include <Arduino.h>
#include <math.h>
#include <string.h>
#include <WiFi.h>
#include <Wire.h>
#include <ArduinoMqttClient.h>
#include <Adafruit_MPU6050.h>
#include <Adafruit_Sensor.h>

#include "WifiSecrets.h" // local-only file; see WifiSecrets.example.h
#ifndef MQTT_USERNAME
#define MQTT_USERNAME ""
#endif
#ifndef MQTT_PASSWORD
#define MQTT_PASSWORD ""
#endif
#include "PinConfig.h"
#include "SafetyModule.h"
#include "TelemetryData.h"

static const char* DEVICE_ID = "cane-01";
static const char* TELEMETRY_TOPIC = "smartcane/cane-01/telemetry";
static const char* EVENT_TOPIC = "smartcane/cane-01/events";
static const char* STATUS_TOPIC = "smartcane/cane-01/status";

static constexpr uint32_t TELEMETRY_INTERVAL_MS = 5000;
static constexpr uint32_t RETRY_INTERVAL_MS = 5000;
static constexpr uint32_t SENSOR_INTERVAL_MS = 200;
static constexpr uint32_t SERIAL_LOG_INTERVAL_MS = 1000;

// Hardware Limits conforming to Smart Cane V2 verified logic
static constexpr float FRONT_LIMIT_CM = 50.0f;
static constexpr float DOWN_LIMIT_CM = 25.0f;

WiFiClient network;
MqttClient mqtt(network);
Adafruit_MPU6050 mpu;
SafetyModule safety;

bool mpuOK = false;
uint32_t lastWifiAttempt = 0;
uint32_t lastMqttAttempt = 0;
uint32_t lastTelemetrySend = 0;
uint32_t lastSensorRead = 0;
uint32_t lastSerialLog = 0;
uint32_t eventCounter = 0;

// Sensor measurements
float frontCM = -1.0f;
float downCM = -1.0f;
float tiltAngle = 0.0f;
int waterADC = 0;
bool isDark = false;
bool frontDanger = false;
bool downDanger = false;

// ================= DISTANCE MEASUREMENT =================
float readDistance(int trigPin, int echoPin) {
  digitalWrite(trigPin, LOW);
  delayMicroseconds(2);
  digitalWrite(trigPin, HIGH);
  delayMicroseconds(10);
  digitalWrite(trigPin, LOW);

  unsigned long duration = pulseIn(echoPin, HIGH, 25000); // 25ms timeout ~4m max
  if (duration == 0) return -1.0f;

  float cm = duration * 0.0343f / 2.0f;
  if (cm < 2.0f || cm > 400.0f) return -1.0f;
  return cm;
}

// ================= MQTT PUBLISH HELPER =================
bool publishMessage(const char* topic, const char* payload, uint8_t qos, bool retained = false) {
  if (!mqtt.beginMessage(topic, retained, qos)) return false;
  mqtt.print(payload);
  return mqtt.endMessage() != 0;
}

// ================= NETWORK STATE =================
void ensureWifi(uint32_t now) {
  if (WiFi.status() == WL_CONNECTED) return;
  if (lastWifiAttempt != 0 && now - lastWifiAttempt < RETRY_INTERVAL_MS) return;
  lastWifiAttempt = now;
  Serial.printf("[WIFI] Connecting to %s...\n", WIFI_SSID);
  WiFi.mode(WIFI_STA);
  WiFi.begin(WIFI_SSID, WIFI_PASSWORD);
}

void ensureMqtt(uint32_t now) {
  if (WiFi.status() != WL_CONNECTED || mqtt.connected()) return;
  if (lastMqttAttempt != 0 && now - lastMqttAttempt < RETRY_INTERVAL_MS) return;
  lastMqttAttempt = now;

  String clientId = String("smartcane-esp32-") + WiFi.macAddress();
  clientId.replace(":", "");
  Serial.printf("[MQTT] Connecting to %s:%d (Client: %s)...\n", MQTT_HOST, MQTT_PORT, clientId.c_str());
  mqtt.setId(clientId.c_str());

  if (mqtt.connect(MQTT_HOST, MQTT_PORT)) {
    Serial.println("[MQTT] Connected successfully!");
    publishMessage(STATUS_TOPIC, "online", 0, true);
  } else {
    Serial.printf("[MQTT] Connection failed, error=%d\n", mqtt.connectError());
  }
}

// ================= SAFETY EVENTS =================
const char* safetyEventName(SafetyEventType type) {
  switch (type) {
    case SafetyEventType::SOS: return "SOS";
    case SafetyEventType::CANE_FALL_ALERT: return "CANE_FALL_ALERT";
    case SafetyEventType::CANCEL: return "CANCEL";
    default: return "NONE";
  }
}

void publishSafetyEvents() {
  SafetyEvent event;
  while (safety.popEvent(event)) {
    char eventId[80];
    char payload[256];
    const uint32_t macSuffix = static_cast<uint32_t>(ESP.getEfuseMac() & 0xFFFFFFFF);
    snprintf(eventId, sizeof(eventId), "cane-01-%08lX-%lu",
             static_cast<unsigned long>(macSuffix),
             static_cast<unsigned long>(++eventCounter));

    snprintf(payload, sizeof(payload),
      "{\"event_id\":\"%s\",\"device_id\":\"%s\",\"type\":\"%s\","
      "\"latitude\":null,\"longitude\":null,\"gps_valid\":false}",
      eventId, DEVICE_ID, safetyEventName(event.type));

    Serial.printf("[EVENT GENERATED] %s (Type: %s)\n", payload, safetyEventName(event.type));
    if (mqtt.connected()) {
      const bool ok = publishMessage(EVENT_TOPIC, payload, 1);
      Serial.printf("[EVENT MQTT] %s (QoS 1)\n", ok ? "Delivered" : "Publish failed");
    } else {
      Serial.println("[EVENT MQTT] Offline; buzzer active locally, event logged in RAM queue");
    }
  }
}

// ================= TELEMETRY =================
void publishTelemetry(uint32_t now) {
  if (!mqtt.connected() || now - lastTelemetrySend < TELEMETRY_INTERVAL_MS) return;
  lastTelemetrySend = now;

  char distanceBuffer[16];
  if (frontCM > 0) {
    snprintf(distanceBuffer, sizeof(distanceBuffer), "%.1f", frontCM);
  } else {
    snprintf(distanceBuffer, sizeof(distanceBuffer), "null");
  }

  char downDistanceBuffer[16];
  if (downCM > 0) {
    snprintf(downDistanceBuffer, sizeof(downDistanceBuffer), "%.1f", downCM);
  } else {
    snprintf(downDistanceBuffer, sizeof(downDistanceBuffer), "null");
  }

  char json[350];
  // water_detected is null because raw ADC is not calibrated yet
  // light_level is 1 (dark) or 0 (light) from LDR DO
  snprintf(json, sizeof(json),
    "{\"device_id\":\"%s\",\"distance_cm\":%s,\"distance_down_cm\":%s,\"latitude\":null,"
    "\"longitude\":null,\"gps_valid\":false,\"water_detected\":null,"
    "\"light_level\":%d,\"led_on\":%s,\"battery_voltage\":null}",
    DEVICE_ID, distanceBuffer, downDistanceBuffer,
    isDark ? 1 : 0,
    isDark ? "true" : "false");

  const bool ok = publishMessage(TELEMETRY_TOPIC, json, 0);
  Serial.printf("[TELEMETRY] %s %s\n", ok ? "OK" : "FAILED", json);
}

// ================= SETUP =================
void setup() {
  Serial.begin(115200);

  // 1. HC-SR04 Pins
  pinMode(Pin::HC_FRONT_TRIG, OUTPUT);
  pinMode(Pin::HC_FRONT_ECHO, INPUT);
  digitalWrite(Pin::HC_FRONT_TRIG, LOW);

  pinMode(Pin::HC_DOWN_TRIG, OUTPUT);
  pinMode(Pin::HC_DOWN_ECHO, INPUT);
  digitalWrite(Pin::HC_DOWN_TRIG, LOW);

  // 2. SOS Button & Buzzer
  pinMode(Pin::SOS_BUTTON, INPUT_PULLUP);
  pinMode(Pin::BUZZER_DRIVER, OUTPUT);
  digitalWrite(Pin::BUZZER_DRIVER, LOW);

  // 3. Environment Sensors & Night LED
  pinMode(Pin::LDR_DO, INPUT);
  pinMode(Pin::LED, OUTPUT);
  digitalWrite(Pin::LED, LOW);
  pinMode(Pin::WATER_ADC, INPUT);

  // 4. MPU6050 I2C
  Wire.begin(Pin::MPU_SDA, Pin::MPU_SCL);
  mpuOK = mpu.begin(0x68, &Wire);

  Serial.println("==========================================");
  Serial.println("   SMART CANE V3 (V2 Core + Live MQTT)   ");
  Serial.printf("   MPU6050: %s\n", mpuOK ? "ONLINE" : "FAILED / OFFLINE");
  Serial.println("==========================================");

  // 5. Safety Module begin
  safety.begin(digitalRead(Pin::SOS_BUTTON) == LOW, millis());

  // 6. Network & MQTT Configuration
  WiFi.mode(WIFI_STA);
  mqtt.setKeepAliveInterval(60000);
  mqtt.setConnectionTimeout(1000); // Bounds blocking to protect real-time safety loop
  mqtt.setTxPayloadSize(512);

  if (strlen(MQTT_USERNAME) > 0) {
    mqtt.setUsernamePassword(MQTT_USERNAME, MQTT_PASSWORD);
  }
  const char* willPayload = "offline";
  mqtt.beginWill(STATUS_TOPIC, static_cast<unsigned short>(strlen(willPayload)), true, 0);
  mqtt.print(willPayload);
  mqtt.endWill();

  ensureWifi(millis());
}

// ================= LOOP =================
void loop() {
  const uint32_t now = millis();

  // 1. SOS Button and Tilt Safety Sampling
  if (mpuOK) {
    sensors_event_t a, g, temp;
    mpu.getEvent(&a, &g, &temp);
    float ax = a.acceleration.x;
    float ay = a.acceleration.y;
    float az = a.acceleration.z;
    float magnitude = sqrtf(ax * ax + ay * ay + az * az);
    if (magnitude >= 0.01f) {
      float ratio = constrain(az / magnitude, -1.0f, 1.0f);
      tiltAngle = acosf(ratio) * 180.0f / PI;
    }
  } else {
    tiltAngle = 0.0f;
  }

  bool rawButtonLow = (digitalRead(Pin::SOS_BUTTON) == LOW);
  safety.update(rawButtonLow, tiltAngle, now);

  // 2. Light Sensor DO & Night LED
  isDark = (digitalRead(Pin::LDR_DO) == HIGH);
  digitalWrite(Pin::LED, isDark ? HIGH : LOW);

  // 3. Periodic Sensor Measurement (Non-blocking cycle)
  if (now - lastSensorRead >= SENSOR_INTERVAL_MS) {
    lastSensorRead = now;

    // Front distance
    frontCM = readDistance(Pin::HC_FRONT_TRIG, Pin::HC_FRONT_ECHO);

    // 60ms delay between two ultrasonic sensors to eliminate acoustic echo interference
    delay(60);

    // Down distance
    downCM = readDistance(Pin::HC_DOWN_TRIG, Pin::HC_DOWN_ECHO);

    // Obstacle danger evaluation
    frontDanger = (frontCM > 0 && frontCM < FRONT_LIMIT_CM);
    downDanger = (downCM > DOWN_LIMIT_CM);

    // Raw Water ADC
    waterADC = analogRead(Pin::WATER_ADC);
  }

  // 4. Local Buzzer Control (Transistor switch: digitalWrite HIGH/LOW)
  bool buzzerActive = false;
  if (safety.isEmergency()) {
    // SOS Rescue Alarm or Suspected Fall Alert -> Continuous Loud Tone
    buzzerActive = true;
  } else if (frontDanger || downDanger) {
    // Obstacle danger -> 1s ON / 1s OFF beep
    buzzerActive = ((now % 2000) < 1000);
  } else {
    buzzerActive = false;
  }
  digitalWrite(Pin::BUZZER_DRIVER, buzzerActive ? HIGH : LOW);

  // 5. Wi-Fi and MQTT Maintenance
  const bool wifiConnected = (WiFi.status() == WL_CONNECTED);
  static bool wasWifiConnected = false;
  if (wifiConnected && !wasWifiConnected) {
    Serial.printf("[WIFI] Connected! IP: %s\n", WiFi.localIP().toString().c_str());
  } else if (!wifiConnected && wasWifiConnected) {
    Serial.println("[WIFI] Disconnected!");
  }
  wasWifiConnected = wifiConnected;

  if (!wifiConnected) {
    ensureWifi(now);
  } else {
    ensureMqtt(now);
    if (mqtt.connected()) {
      mqtt.poll();
      publishTelemetry(now);
    }
  }

  // 6. Publish Safety Events (QoS 1)
  publishSafetyEvents();

  // 7. Serial Diagnostics
  if (now - lastSerialLog >= SERIAL_LOG_INTERVAL_MS) {
    lastSerialLog = now;
    Serial.printf("[STATUS] Front: %.1f cm (D:%s) | Down: %.1f cm (D:%s) | Tilt: %.1f deg | WaterADC: %d | LDR: %d | Fall: %s | Rescue: %s | Buzzer: %s | MQTT: %s\n",
                  frontCM, frontDanger ? "YES" : "NO",
                  downCM, downDanger ? "YES" : "NO",
                  tiltAngle, waterADC, isDark ? 1 : 0,
                  safety.isFallAlarm() ? "ACTIVE" : "IDLE",
                  safety.isRescueAlarm() ? "ACTIVE" : "IDLE",
                  buzzerActive ? "ON" : "OFF",
                  mqtt.connected() ? "ONLINE" : "OFFLINE");
  }

  delay(5);
}
