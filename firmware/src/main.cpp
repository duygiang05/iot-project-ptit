#include <Arduino.h>
#include <math.h>
#include <string.h>
#include <time.h>
#include <WiFi.h>
#include <Wire.h>
#include <HardwareSerial.h>
#include <esp_system.h>
#include <ArduinoMqttClient.h>
#include <Adafruit_MPU6050.h>
#include <Adafruit_Sensor.h>
#include <TinyGPSPlus.h>

#ifndef ENABLE_V5_PROTOCOL
#define ENABLE_V5_PROTOCOL 0
#endif
#ifndef ENABLE_VOICE_MOCK
#define ENABLE_VOICE_MOCK 0
#endif
#ifndef ENABLE_V5_REAL
#define ENABLE_V5_REAL 0
#endif
#ifndef ENABLE_DUAL_DEMO
#define ENABLE_DUAL_DEMO 0
#endif
#if ENABLE_V5_REAL && (!ENABLE_V5_PROTOCOL || ENABLE_VOICE_MOCK)
#error REAL requires V5 protocol and cannot enable mock voice
#endif
#if ENABLE_V5_PROTOCOL
#include <ArduinoJson.h>
#include "OfflineEventQueue.h"
#include "PreferencesEventStore.h"
#include "CommandGate.h"
#include "UtcTime.h"
#if ENABLE_VOICE_MOCK
#include "VoiceManager.h"
#endif
#endif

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

#if ENABLE_V5_REAL
#define CANE_DEVICE_ID "cane-connect-01"
#else
#define CANE_DEVICE_ID "cane-01"
#endif
static const char* DEVICE_ID = CANE_DEVICE_ID;
static const char* TELEMETRY_TOPIC = "smartcane/" CANE_DEVICE_ID "/telemetry";
static const char* EVENT_TOPIC = "smartcane/" CANE_DEVICE_ID "/events";
static const char* STATUS_TOPIC = "smartcane/" CANE_DEVICE_ID "/status";
static const char* COMMAND_TOPIC = "smartcane/" CANE_DEVICE_ID "/commands";
#if ENABLE_V5_PROTOCOL
static const char* EVENT_ACK_TOPIC = "smartcane/" CANE_DEVICE_ID "/event-acks";
#if ENABLE_V5_REAL
PreferencesEventStore eventStore("sc-v5-real");
#else
PreferencesEventStore eventStore;
#endif
OfflineEventQueue pendingEvents(eventStore);
uint32_t lastEventRetry = 0;
uint32_t telemetrySequence = 0;
uint32_t retryOffset = 0;
CommandGate commandGate;
char lastStoredSosId[80] = {};
static const char* COMMAND_ACK_TOPIC = "smartcane/" CANE_DEVICE_ID "/command-acks";
#if ENABLE_VOICE_MOCK
class SerialVoicePlayer : public IVoicePlayer {
 public:
  VoiceResult start(VoiceClip clip) override {
    Serial.printf("[VOICE] SIMULATED: %s\n", VoiceManager::name(clip));
    return VoiceResult::SIMULATED;
  }
};
SerialVoicePlayer serialVoicePlayer;
VoiceManager voiceManager(serialVoicePlayer);
#endif

bool safeIdentifier(const char* value, size_t maxLength) {
  if (!value || !value[0] || strlen(value) >= maxLength) return false;
  for (const char* c = value; *c; ++c)
    if (!((*c >= 'a' && *c <= 'z') || (*c >= 'A' && *c <= 'Z') ||
          (*c >= '0' && *c <= '9') || *c == '-' || *c == '_')) return false;
  return true;
}

#endif

// Keep the live dashboard responsive without writing two database rows per
// second.  Safety decisions remain local and run every loop; only telemetry
// persistence/streaming is rate-limited here.
static constexpr uint32_t TELEMETRY_INTERVAL_MS = 1000;
static constexpr uint32_t RETRY_INTERVAL_MS = 5000;
static constexpr uint32_t SENSOR_INTERVAL_MS = 200;
static constexpr uint32_t SERIAL_LOG_INTERVAL_MS = 1000;

// Hardware Limits conforming to Smart Cane V2 verified logic
static constexpr float FRONT_LIMIT_CM = 50.0f;
static constexpr float DOWN_LIMIT_CM = 25.0f;

// Dynamic cane control state (2-way commands: FIND_CANE, SET_MODE, SET_LED, CAREGIVER_ACK)
enum class CaneMode : uint8_t { OUTDOOR = 0, INDOOR = 1, SILENT = 2 };
enum class LedMode : uint8_t { AUTO = 0, ON = 1, OFF = 2 };
CaneMode caneMode = CaneMode::OUTDOOR;
LedMode ledMode = LedMode::AUTO;
float activeFrontLimitCm = FRONT_LIMIT_CM;
bool obstacleBuzzerEnabled = true;
uint32_t findUntilMs = 0;
uint32_t reassuranceUntilMs = 0;
uint32_t reassuranceStartMs = 0;
#if ENABLE_DUAL_DEMO
char lastDualCmdId[96] = {};
#endif

const char* caneModeName(CaneMode m) {
  switch (m) {
    case CaneMode::INDOOR: return "INDOOR";
    case CaneMode::SILENT: return "SILENT";
    default: return "OUTDOOR";
  }
}

const char* ledModeName(LedMode m) {
  switch (m) {
    case LedMode::ON: return "ON";
    case LedMode::OFF: return "OFF";
    default: return "AUTO";
  }
}

void applyCaneMode(CaneMode m) {
  caneMode = m;
  switch (m) {
    case CaneMode::INDOOR:
      activeFrontLimitCm = 30.0f;
      obstacleBuzzerEnabled = false;
      break;
    case CaneMode::SILENT:
      activeFrontLimitCm = 50.0f;
      obstacleBuzzerEnabled = false;
      break;
    default:
      activeFrontLimitCm = 70.0f;
      obstacleBuzzerEnabled = true;
      break;
  }
}
// Measured with the installed 3-pin sensor: dry is normally below ~100 ADC
// and wet is around 250+ ADC. Keep hysteresis to prevent borderline noise.
static constexpr uint8_t WATER_ADC_SAMPLES = 8;
static constexpr int WATER_WET_THRESHOLD_ADC = 180;
static constexpr int WATER_DRY_THRESHOLD_ADC = 120;
static constexpr uint8_t WATER_CONFIRM_SAMPLES = 3;
static constexpr uint8_t WATER_CLEAR_SAMPLES = 3;
static constexpr uint32_t GPS_FIX_MAX_AGE_MS = 10000;
static constexpr uint32_t MOTOR_OBSTACLE_CYCLE_MS = 4000;
static constexpr uint32_t MOTOR_OBSTACLE_ON_MS = 1000;

WiFiClient network;
MqttClient mqtt(network);
Adafruit_MPU6050 mpu;
HardwareSerial gpsSerial(2);
TinyGPSPlus gps;
SafetyModule safety;

bool mpuOK = false;
uint32_t lastWifiAttempt = 0;
uint32_t lastMqttAttempt = 0;
uint32_t lastTelemetrySend = 0;
uint32_t lastSensorRead = 0;
uint32_t lastSerialLog = 0;
uint32_t eventCounter = 0;
uint32_t bootNonce = 0;
uint32_t lastGpsChars = 0;

// Sensor measurements
float frontCM = -1.0f;
float downCM = -1.0f;
float tiltAngle = 0.0f;
int waterADC = 0;
bool waterDetected = false;
uint8_t waterConfirmCount = 0;
uint8_t waterClearCount = 0;
bool isDark = false;
bool frontDanger = false;
bool downDanger = false;
bool motorActive = false;
float lastAccelX = 0.0f;
float lastAccelY = 0.0f;
float lastAccelZ = 0.0f;

int readWaterAdcAverage() {
  uint32_t waterSum = 0;
  for (uint8_t i = 0; i < WATER_ADC_SAMPLES; ++i) {
    waterSum += analogRead(Pin::WATER_ADC);
    delayMicroseconds(250);
  }
  return static_cast<int>(waterSum / WATER_ADC_SAMPLES);
}

void updateWaterDetection(int sample) {
  const bool wetCandidate = sample >= WATER_WET_THRESHOLD_ADC;
  const bool dryCandidate = sample <= WATER_DRY_THRESHOLD_ADC;

  if (!waterDetected) {
    waterClearCount = 0;
    if (wetCandidate) {
      if (waterConfirmCount < WATER_CONFIRM_SAMPLES) ++waterConfirmCount;
      if (waterConfirmCount >= WATER_CONFIRM_SAMPLES) {
        waterDetected = true;
        waterConfirmCount = 0;
        Serial.printf("[WATER] DETECTED adc=%d threshold=%d\n",
                      sample, WATER_WET_THRESHOLD_ADC);
      }
    } else {
      waterConfirmCount = 0;
    }
  } else {
    waterConfirmCount = 0;
    if (dryCandidate) {
      if (waterClearCount < WATER_CLEAR_SAMPLES) ++waterClearCount;
      if (waterClearCount >= WATER_CLEAR_SAMPLES) {
        waterDetected = false;
        waterClearCount = 0;
        Serial.printf("[WATER] CLEARED adc=%d threshold=%d\n",
                      sample, WATER_DRY_THRESHOLD_ADC);
      }
    } else {
      waterClearCount = 0;
    }
  }
}

bool hasFreshGpsFix() {
  return gps.location.isValid() && gps.location.age() <= GPS_FIX_MAX_AGE_MS;
}

void updateGps() {
  while (gpsSerial.available() > 0) {
    gps.encode(gpsSerial.read());
  }
}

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

bool initMpu() {
  // AD0 low is 0x68; AD0 high is 0x69. Support both common modules.
  if (mpu.begin(0x68, &Wire)) {
    Serial.println("[MPU] ONLINE at I2C address 0x68");
    return true;
  }
  if (mpu.begin(0x69, &Wire)) {
    Serial.println("[MPU] ONLINE at I2C address 0x69");
    return true;
  }
  Serial.println("[MPU] ERROR: no MPU6050 at 0x68 or 0x69");
  Serial.println("[MPU] Check VCC=3V3, GND, SDA=GPIO21, SCL=GPIO22 and AD0");
  return false;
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
#if ENABLE_V5_REAL
  Serial.println("[WIFI] Connecting to configured network...");
#else
  Serial.printf("[WIFI] Connecting to %s...\n", WIFI_SSID);
#endif
  WiFi.mode(WIFI_STA);
  // Abort a previous association attempt before applying the next one.
  // Repeated WiFi.begin() calls while the ESP32 is still associating cause
  // "sta is connecting, cannot set config" and leave MQTT offline forever.
  WiFi.disconnect(false, false);
  delay(50);
  WiFi.setAutoReconnect(true);
  WiFi.begin(WIFI_SSID, WIFI_PASSWORD);
}

void ensureMqtt(uint32_t now) {
  if (WiFi.status() != WL_CONNECTED || mqtt.connected()) return;
  if (lastMqttAttempt != 0 && now - lastMqttAttempt < RETRY_INTERVAL_MS) return;
  lastMqttAttempt = now;
#if ENABLE_V5_REAL
  if (!MQTT_USERNAME[0] || !MQTT_PASSWORD[0] ||
      !strcmp(MQTT_PASSWORD, "REPLACE_WITH_PRIVATE_PASSWORD")) {
    static bool warned = false;
    if (!warned) Serial.println("[MQTT] REAL credentials missing; local safety remains active");
    warned = true;
    return;
  }
#endif

  String clientId = String("smartcane-esp32-") + WiFi.macAddress();
  clientId.replace(":", "");
#if ENABLE_V5_REAL
  Serial.println("[MQTT] Connecting to configured demo broker...");
#else
  Serial.printf("[MQTT] Connecting to %s:%d (Client: %s)...\n", MQTT_HOST, MQTT_PORT, clientId.c_str());
#endif
  mqtt.setId(clientId.c_str());

  if (mqtt.connect(MQTT_HOST, MQTT_PORT)) {
    Serial.println("[MQTT] Connected successfully!");
    mqtt.subscribe(COMMAND_TOPIC, 1);
#if ENABLE_V5_PROTOCOL
    mqtt.subscribe(EVENT_ACK_TOPIC, 1);
#endif
    Serial.printf("[MQTT] Subscribed to %s\n", COMMAND_TOPIC);
    publishMessage(STATUS_TOPIC, "online", 0, true);
  } else {
    Serial.printf("[MQTT] Connection failed, error=%d\n", mqtt.connectError());
  }
}

void handleMqttCommand(uint32_t nowMs) {
  const int messageSize = mqtt.parseMessage();
  if (messageSize <= 0) return;
  if (messageSize > 1024) {
    while (mqtt.available()) mqtt.read();
    Serial.println("[MQTT] discarded oversized command/ACK");
    return;
  }

  const String topic = mqtt.messageTopic();
  String payload;
  payload.reserve(static_cast<size_t>(messageSize));
  while (mqtt.available()) payload += static_cast<char>(mqtt.read());
  payload.trim();

#if ENABLE_V5_PROTOCOL
  if (topic == EVENT_ACK_TOPIC) {
    JsonDocument ack;
    if (messageSize <= 512 && !deserializeJson(ack, payload) &&
        ack["schema_version"].is<int>() && ack["schema_version"].as<int>() == 5 &&
        ack["device_id"].is<const char*>() && ack["event_id"].is<const char*>() &&
        ack["status"].is<const char*>()) {
      const PendingEvent* matching = nullptr;
      for (size_t i = 0; i < pendingEvents.size(); ++i) {
        const PendingEvent* item = pendingEvents.atOffset(i);
        if (item && !strcmp(item->eventId, ack["event_id"].as<const char*>())) matching = item;
      }
      const bool wasSos = matching && strstr(matching->payload, "\"type\":\"SOS\"");
      const bool stored = pendingEvents.acknowledge(ack["device_id"].as<const char*>(),
          DEVICE_ID, ack["event_id"].as<const char*>(), ack["status"].as<const char*>());
      if (stored && wasSos) {
        strncpy(lastStoredSosId, ack["event_id"].as<const char*>(), sizeof(lastStoredSosId) - 1);
#if ENABLE_VOICE_MOCK
        voiceManager.request(VoiceClip::SOS_STORED, nowMs);
#endif
      }
      Serial.printf("[EVENT ACK] %s\n", stored ? "STORED" : "ignored");
    }
    return;
  }
  if (topic == COMMAND_TOPIC && payload.startsWith("{")) {
    JsonDocument command;
    if (messageSize > 512 || deserializeJson(command, payload) ||
        !command["device_id"].is<const char*>() ||
        strcmp(command["device_id"].as<const char*>(), DEVICE_ID) ||
        !command["type"].is<const char*>()) return;
    const char* type = command["type"].as<const char*>();
    const char* commandId = command["command_id"].is<const char*>() ? command["command_id"].as<const char*>() : "";
    const char* target = command["target_event_id"].is<const char*>() ? command["target_event_id"].as<const char*>() : "";

    // Practical 2-way commands: FIND_CANE, SET_MODE, SET_LED, CANCEL_SOS
    if (!strcmp(type, "FIND_CANE")) {
      uint32_t durS = command["duration_s"].is<uint32_t>() ? command["duration_s"].as<uint32_t>() : 10;
      if (durS < 3) durS = 3;
      if (durS > 30) durS = 30;
      findUntilMs = nowMs + durS * 1000UL;
      Serial.printf("[COMMAND] FIND_CANE active for %lus\n", static_cast<unsigned long>(durS));
      if (safeIdentifier(commandId, 96)) {
        char reply[256];
        snprintf(reply, sizeof(reply),
          "{\"schema_version\":5,\"device_id\":\"%s\",\"command_id\":\"%s\",\"target_event_id\":\"%s\",\"status\":\"APPLIED\",\"voice_status\":\"UNAVAILABLE\"}",
          DEVICE_ID, commandId, target);
        publishMessage(COMMAND_ACK_TOPIC, reply, 1);
      }
      return;
    }
    if (!strcmp(type, "SET_MODE")) {
      const char* mode = command["mode"].is<const char*>() ? command["mode"].as<const char*>() : "OUTDOOR";
      if (!strcmp(mode, "INDOOR")) applyCaneMode(CaneMode::INDOOR);
      else if (!strcmp(mode, "SILENT")) applyCaneMode(CaneMode::SILENT);
      else applyCaneMode(CaneMode::OUTDOOR);
      Serial.printf("[COMMAND] SET_MODE=%s (limit=%.0fcm buzzer=%s)\n",
                    caneModeName(caneMode), activeFrontLimitCm, obstacleBuzzerEnabled ? "ON" : "OFF");
      if (safeIdentifier(commandId, 96)) {
        char reply[256];
        snprintf(reply, sizeof(reply),
          "{\"schema_version\":5,\"device_id\":\"%s\",\"command_id\":\"%s\",\"target_event_id\":\"%s\",\"status\":\"APPLIED\",\"voice_status\":\"UNAVAILABLE\"}",
          DEVICE_ID, commandId, target);
        publishMessage(COMMAND_ACK_TOPIC, reply, 1);
      }
      return;
    }
    if (!strcmp(type, "SET_LED")) {
      const char* led = command["led"].is<const char*>() ? command["led"].as<const char*>() : "AUTO";
      if (!strcmp(led, "ON")) ledMode = LedMode::ON;
      else if (!strcmp(led, "OFF")) ledMode = LedMode::OFF;
      else ledMode = LedMode::AUTO;
      Serial.printf("[COMMAND] SET_LED=%s\n", ledModeName(ledMode));
      if (safeIdentifier(commandId, 96)) {
        char reply[256];
        snprintf(reply, sizeof(reply),
          "{\"schema_version\":5,\"device_id\":\"%s\",\"command_id\":\"%s\",\"target_event_id\":\"%s\",\"status\":\"APPLIED\",\"voice_status\":\"UNAVAILABLE\"}",
          DEVICE_ID, commandId, target);
        publishMessage(COMMAND_ACK_TOPIC, reply, 1);
      }
      return;
    }
    if (!strcmp(type, "CANCEL_SOS")) {
      findUntilMs = 0;
      reassuranceUntilMs = 0;
      safety.cancel(nowMs);
      Serial.println("[COMMAND] CANCEL_SOS (JSON)");
      if (safeIdentifier(commandId, 96)) {
        char reply[256];
        snprintf(reply, sizeof(reply),
          "{\"schema_version\":5,\"device_id\":\"%s\",\"command_id\":\"%s\",\"target_event_id\":\"%s\",\"status\":\"APPLIED\",\"voice_status\":\"UNAVAILABLE\"}",
          DEVICE_ID, commandId, target);
        publishMessage(COMMAND_ACK_TOPIC, reply, 1);
      }
      return;
    }

    if (!command["command_id"].is<const char*>() ||
        !command["target_event_id"].is<const char*>()) return;
    if (!safeIdentifier(commandId, 96) || !safeIdentifier(target, 80)) return;
#if ENABLE_DUAL_DEMO
    CommandDecision decision = CommandDecision::REJECTED;
    if (!strcmp(type, "CAREGIVER_ACK")) {
      if (!strcmp(commandId, lastDualCmdId)) {
        decision = CommandDecision::DUPLICATE;
      } else {
        strncpy(lastDualCmdId, commandId, sizeof(lastDualCmdId) - 1);
        decision = CommandDecision::APPLIED;
      }
    }
#else
    const auto decision = commandGate.check(DEVICE_ID, DEVICE_ID, commandId,
        target, lastStoredSosId, type,
        parseUtcSeconds(command["issued_at"].as<const char*>()),
        parseUtcSeconds(command["expires_at"].as<const char*>()),
        static_cast<int64_t>(time(nullptr)));
#endif
    if (decision == CommandDecision::APPLIED && !strcmp(type, "CAREGIVER_ACK")) {
      // Physical reassurance: transition from continuous panic siren to 3 calm confirmation pulses + LED beacon
      if (safety.isEmergency() || safety.isFallWarning()) {
        safety.cancel(nowMs);
      }
      reassuranceStartMs = nowMs;
      reassuranceUntilMs = nowMs + 6000UL;
    }
    const char* voiceStatus = "UNAVAILABLE";
#if ENABLE_VOICE_MOCK
    if (decision == CommandDecision::APPLIED &&
        voiceManager.request(VoiceClip::CAREGIVER_ACK, nowMs)) voiceStatus = "QUEUED";
    if (decision == CommandDecision::DUPLICATE) voiceStatus = "QUEUED";
#endif
    char reply[320];
    const int written = snprintf(reply, sizeof(reply),
      "{\"schema_version\":5,\"device_id\":\"%s\",\"command_id\":\"%s\","
      "\"target_event_id\":\"%s\",\"status\":\"%s\",\"voice_status\":\"%s\"}",
      DEVICE_ID, commandId, target,
      decision == CommandDecision::REJECTED ? "REJECTED" : "APPLIED", voiceStatus);
    if (written > 0 && written < static_cast<int>(sizeof(reply)))
      publishMessage(COMMAND_ACK_TOPIC, reply, 1);
    Serial.printf("[COMMAND] id=%s result=%s voice=%s\n", commandId,
                  decision == CommandDecision::REJECTED ? "REJECTED" : "APPLIED", voiceStatus);
    return;
  }
#endif
#if !ENABLE_V5_PROTOCOL || ENABLE_DUAL_DEMO
  Serial.printf("[MQTT COMMAND] topic=%s payload=%s\n", topic.c_str(), payload.c_str());
  if (topic == COMMAND_TOPIC && payload == "CANCEL_SOS") {
    findUntilMs = 0;
    reassuranceUntilMs = 0;
    safety.cancel(nowMs);
  }
#endif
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
#if ENABLE_V5_PROTOCOL
  SafetyEvent event;
  // Capture once, before checking MQTT. The persisted payload is replayed
  // byte-for-byte after reconnect or reboot; a PUBACK never removes it.
  if (safety.peekEvent(event)) {
#if ENABLE_VOICE_MOCK
    if (event.type == SafetyEventType::SOS) voiceManager.request(VoiceClip::SOS_LOCAL, millis());
#endif
    char eventId[80];
    char payload[384];
    const uint32_t macSuffix = static_cast<uint32_t>(ESP.getEfuseMac() & 0xFFFFFFFF);
    snprintf(eventId, sizeof(eventId), "%s-%08lX-%08lX-%lu", DEVICE_ID,
             static_cast<unsigned long>(macSuffix),
             static_cast<unsigned long>(bootNonce),
             static_cast<unsigned long>(++eventCounter));
    const bool fix = hasFreshGpsFix();
    char coords[96];
    if (fix) snprintf(coords, sizeof(coords), "\"latitude\":%.6f,\"longitude\":%.6f,",
                      gps.location.lat(), gps.location.lng());
    else strcpy(coords, "\"latitude\":null,\"longitude\":null,");
    const int length = snprintf(payload, sizeof(payload),
      "{\"schema_version\":5,\"event_id\":\"%s\",\"device_id\":\"%s\",\"type\":\"%s\","
      "\"boot_id\":\"%08lX\",\"occurred_ms\":%lu,%s\"gps_valid\":%s,\"location_source\":\"%s\"}",
      eventId, DEVICE_ID, safetyEventName(event.type), static_cast<unsigned long>(bootNonce),
      static_cast<unsigned long>(event.occurredAtMs), coords,
      fix ? "true" : "false", fix ? "GNSS" : "NONE");
    if (length > 0 && length < static_cast<int>(sizeof(payload)) &&
        pendingEvents.enqueue(eventId, payload)) {
      SafetyEvent captured;
      safety.popEvent(captured);
      Serial.printf("[EVENT QUEUED] %s pending=%u\n", eventId,
                    static_cast<unsigned>(pendingEvents.size()));
    } else {
      // Do not pop the RAM event if persistence failed or all slots are full.
      // The existing local alarm remains active independently of transport.
      static uint32_t lastWarning = 0;
      if (millis() - lastWarning >= 5000) {
        lastWarning = millis();
        Serial.println("[EVENT STORAGE] DEGRADED: pending event not persisted");
      }
    }
  }
  const PendingEvent* next = pendingEvents.atOffset(retryOffset);
  if (mqtt.connected() && next && (lastEventRetry == 0 || millis() - lastEventRetry >= 5000)) {
    lastEventRetry = millis();
    const bool ok = publishMessage(EVENT_TOPIC, next->payload, 1);
    Serial.printf("[EVENT RETRY] %s id=%s\n", ok ? "broker accepted" : "failed", next->eventId);
    if (ok) ++retryOffset;
  }
#else
  SafetyEvent event;
  // Do not remove an event until MQTT confirms publication.  Previously an
  // offline/reconnecting MQTT connection silently discarded SOS events.
  while (mqtt.connected() && safety.peekEvent(event)) {
    char eventId[80];
    char payload[256];
    const uint32_t macSuffix = static_cast<uint32_t>(ESP.getEfuseMac() & 0xFFFFFFFF);
    // eventCounter resets after every reboot/upload. Include a random boot
    // nonce so the backend deduplication never drops a valid SOS after reset.
    snprintf(eventId, sizeof(eventId), "%s-%08lX-%08lX-%lu", DEVICE_ID,
             static_cast<unsigned long>(macSuffix),
             static_cast<unsigned long>(bootNonce),
             static_cast<unsigned long>(++eventCounter));

    if (hasFreshGpsFix()) {
      snprintf(payload, sizeof(payload),
        "{\"event_id\":\"%s\",\"device_id\":\"%s\",\"type\":\"%s\"," 
        "\"latitude\":%.6f,\"longitude\":%.6f,\"gps_valid\":true}",
        eventId, DEVICE_ID, safetyEventName(event.type), gps.location.lat(), gps.location.lng());
    } else {
      snprintf(payload, sizeof(payload),
        "{\"event_id\":\"%s\",\"device_id\":\"%s\",\"type\":\"%s\"," 
        "\"latitude\":null,\"longitude\":null,\"gps_valid\":false}",
        eventId, DEVICE_ID, safetyEventName(event.type));
    }

    Serial.printf("[EVENT GENERATED] %s (Type: %s)\n", payload, safetyEventName(event.type));
    const bool ok = publishMessage(EVENT_TOPIC, payload, 1);
    Serial.printf("[EVENT MQTT] %s (QoS 1)\n", ok ? "Delivered" : "Publish failed");
    if (!ok) {
      break;
    }
    SafetyEvent delivered;
    safety.popEvent(delivered);
  }
#endif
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

  char tiltBuffer[16];
  if (mpuOK) {
    snprintf(tiltBuffer, sizeof(tiltBuffer), "%.1f", tiltAngle);
  } else {
    snprintf(tiltBuffer, sizeof(tiltBuffer), "null");
  }

  char json[960];
  const bool fallWarning = safety.isFallWarning();
  const uint32_t fallWarningRemainingMs = safety.fallWarningRemainingMs(now);
  const bool findActive = (findUntilMs != 0 && static_cast<int32_t>(findUntilMs - now) > 0);
  const bool reassuranceActive = (reassuranceUntilMs != 0 && static_cast<int32_t>(reassuranceUntilMs - now) > 0);
  const bool ledOnNow = (ledMode == LedMode::ON) || (ledMode == LedMode::AUTO && isDark) || findActive || reassuranceActive;
  // light_level is 1 (dark) or 0 (light) from LDR DO
  if (hasFreshGpsFix()) {
    snprintf(json, sizeof(json),
      "{\"device_id\":\"%s\",\"distance_cm\":%s,\"distance_down_cm\":%s,\"tilt_angle\":%s,"
      "\"latitude\":%.6f,\"longitude\":%.6f,\"gps_valid\":true,\"water_detected\":%s,\"water_adc\":%d,"
      "\"light_level\":%d,\"led_on\":%s,\"battery_voltage\":null,\"motor_on\":%s,"
      "\"fall_warning\":%s,\"fall_warning_remaining_ms\":%lu,\"sos_active\":%s}",
      DEVICE_ID, distanceBuffer, downDistanceBuffer, tiltBuffer, gps.location.lat(), gps.location.lng(),
      waterDetected ? "true" : "false", waterADC, isDark ? 1 : 0,
      ledOnNow ? "true" : "false", motorActive ? "true" : "false",
      fallWarning ? "true" : "false", static_cast<unsigned long>(fallWarningRemainingMs),
      safety.isEmergency() ? "true" : "false");
  } else {
    snprintf(json, sizeof(json),
      "{\"device_id\":\"%s\",\"distance_cm\":%s,\"distance_down_cm\":%s,\"tilt_angle\":%s,"
      "\"latitude\":null,\"longitude\":null,\"gps_valid\":false,\"water_detected\":%s,\"water_adc\":%d,"
      "\"light_level\":%d,\"led_on\":%s,\"battery_voltage\":null,\"motor_on\":%s,"
      "\"fall_warning\":%s,\"fall_warning_remaining_ms\":%lu,\"sos_active\":%s}",
      DEVICE_ID, distanceBuffer, downDistanceBuffer, tiltBuffer,
      waterDetected ? "true" : "false", waterADC, isDark ? 1 : 0,
      ledOnNow ? "true" : "false", motorActive ? "true" : "false",
      fallWarning ? "true" : "false", static_cast<unsigned long>(fallWarningRemainingMs),
      safety.isEmergency() ? "true" : "false");
  }

#if ENABLE_V5_PROTOCOL
  // Preserve V4 sensor fields while adding V5 source/quality metadata + 2-way cane control state.
  const size_t used = strlen(json);
  if (used > 1 && json[used - 1] == '}') {
    json[used - 1] = 0;
    char extra[420];
    const bool fix = hasFreshGpsFix();
    char measuredAt[36] = "null";
    if (fix && gps.date.isValid() && gps.time.isValid() &&
        gps.date.age() <= GPS_FIX_MAX_AGE_MS && gps.time.age() <= GPS_FIX_MAX_AGE_MS &&
        gps.date.year() >= 2020 && gps.date.year() <= 2100) {
      snprintf(measuredAt, sizeof(measuredAt), "\"%04u-%02u-%02uT%02u:%02u:%02uZ\"",
          gps.date.year(), gps.date.month(), gps.date.day(),
          gps.time.hour(), gps.time.minute(), gps.time.second());
    }
    const unsigned satellites = gps.satellites.isValid() ? gps.satellites.value() : 0;
    const float hdop = gps.hdop.isValid() ? gps.hdop.hdop() : 0.0f;
    snprintf(extra, sizeof(extra),
      ",\"schema_version\":5,\"boot_id\":\"%08lX\",\"seq\":%lu,\"network_type\":\"WIFI\","
      "\"location_source\":\"%s\",\"location_timestamp\":%s,\"gps_satellites\":%u,\"gps_hdop\":%.2f,\"gps_fix_age_ms\":%lu,"
      "\"cane_mode\":\"%s\",\"led_mode\":\"%s\",\"find_active\":%s,\"reassurance_active\":%s}",
      static_cast<unsigned long>(bootNonce), static_cast<unsigned long>(++telemetrySequence),
      fix ? "GNSS" : "NONE", measuredAt, satellites, hdop,
      fix ? static_cast<unsigned long>(gps.location.age()) : 0UL,
      caneModeName(caneMode), ledModeName(ledMode),
      findActive ? "true" : "false", reassuranceActive ? "true" : "false");
    if (used + strlen(extra) < sizeof(json)) strcat(json, extra);
    else { json[used - 1] = '}'; json[used] = 0; }
  }
#endif
  const bool ok = publishMessage(TELEMETRY_TOPIC, json, 0);
#if ENABLE_V5_REAL
  Serial.printf("[TELEMETRY] %s device=%s\n", ok ? "OK" : "FAILED", DEVICE_ID);
#else
  Serial.printf("[TELEMETRY] %s %s\n", ok ? "OK" : "FAILED", json);
#endif
}

// ================= SETUP =================
void setup() {
  Serial.begin(115200);
  bootNonce = esp_random();
  if (bootNonce == 0) bootNonce = micros();
  Serial.printf("[EVENTS] boot nonce=%08lX\n", static_cast<unsigned long>(bootNonce));
#if ENABLE_V5_PROTOCOL
  if (eventStore.begin()) pendingEvents.recover();
  else Serial.println("[EVENT STORAGE] NVS unavailable; events remain in SafetyModule RAM");
  Serial.printf("[EVENT STORAGE] recovered=%u degraded=%s\n",
      static_cast<unsigned>(pendingEvents.size()), pendingEvents.degraded() ? "YES" : "NO");
#endif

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
  pinMode(Pin::MOTOR_DRIVER, OUTPUT);
  digitalWrite(Pin::MOTOR_DRIVER, LOW);

  // 3. Environment Sensors & Night LED
  pinMode(Pin::LDR_DO, INPUT);
  pinMode(Pin::LED, OUTPUT);
  digitalWrite(Pin::LED, LOW);
  pinMode(Pin::WATER_ADC, INPUT);
  analogSetPinAttenuation(Pin::WATER_ADC, ADC_11db);

  // 4. MPU6050 I2C
  Wire.begin(Pin::MPU_SDA, Pin::MPU_SCL);
  mpuOK = initMpu();

  Serial.println("==========================================");
  gpsSerial.begin(9600, SERIAL_8N1, Pin::GPS_RX, Pin::GPS_TX);

  Serial.println("   SMART CANE V4 (GPS + Motor + Live MQTT)   ");
  Serial.printf("   MPU6050: %s\n", mpuOK ? "ONLINE" : "FAILED / OFFLINE - TILT=0");
  Serial.println("==========================================");

  // 5. Safety Module begin
  safety.begin(digitalRead(Pin::SOS_BUTTON), millis());

  // 6. Network & MQTT Configuration
  WiFi.mode(WIFI_STA);
  mqtt.setKeepAliveInterval(60000);
  mqtt.setConnectionTimeout(1000); // Bounds blocking to protect real-time safety loop
  mqtt.setTxPayloadSize(1024);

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

  // UART2 GPS parsing is non-blocking; invalid/stale fixes never enter telemetry.
  updateGps();

  // 1. SOS Button and Tilt Safety Sampling
  if (mpuOK) {
    sensors_event_t a, g, temp;
    mpu.getEvent(&a, &g, &temp);
    float ax = a.acceleration.x;
    float ay = a.acceleration.y;
    float az = a.acceleration.z;
    lastAccelX = ax;
    lastAccelY = ay;
    lastAccelZ = az;
    float magnitude = sqrtf(ax * ax + ay * ay + az * az);
    if (magnitude >= 0.01f) {
      // The current hardware is tested flat on the table.  For the cane,
      // upright must be 0 deg; therefore convert the MPU Z-vs-gravity angle
      // (flat = 0, upright = 90) into the cane angle (upright = 0, flat = 90).
      float ratio = constrain(az / magnitude, -1.0f, 1.0f);
      float boardFromFlat = acosf(ratio) * 180.0f / PI;
      tiltAngle = fabsf(90.0f - boardFromFlat);
    }
  } else {
    tiltAngle = 0.0f;
  }

  const bool rawButtonLevel = digitalRead(Pin::SOS_BUTTON);
  safety.update(rawButtonLevel, tiltAngle, now);
  if (rawButtonLevel == LOW && findUntilMs != 0 && static_cast<int32_t>(findUntilMs - now) > 0) {
    // Pressing the physical button immediately stops Find My Cane
    findUntilMs = 0;
  }

  // Expire Find Cane / Reassurance timers cleanly
  if (findUntilMs != 0 && static_cast<int32_t>(findUntilMs - now) <= 0) findUntilMs = 0;
  if (reassuranceUntilMs != 0 && static_cast<int32_t>(reassuranceUntilMs - now) <= 0) reassuranceUntilMs = 0;
  const bool findActive = (findUntilMs != 0);
  const bool reassuranceActive = (reassuranceUntilMs != 0);

  // 2. Light Sensor DO & Night LED (with remote override + Find/Reassurance beacon flash)
  isDark = (digitalRead(Pin::LDR_DO) == HIGH);
  bool ledOutput = false;
  if (findActive || reassuranceActive) {
    ledOutput = ((now % 300) < 150); // Rapid visual locator beacon
  } else if (ledMode == LedMode::ON) {
    ledOutput = true;
  } else if (ledMode == LedMode::OFF) {
    ledOutput = false;
  } else {
    ledOutput = isDark;
  }
  digitalWrite(Pin::LED, ledOutput ? HIGH : LOW);

  // 3. Periodic Sensor Measurement (Non-blocking cycle)
  if (now - lastSensorRead >= SENSOR_INTERVAL_MS) {
    lastSensorRead = now;

    // Front distance
    frontCM = readDistance(Pin::HC_FRONT_TRIG, Pin::HC_FRONT_ECHO);

    // 60ms delay between two ultrasonic sensors to eliminate acoustic echo interference
    delay(60);

    // Down distance
    downCM = readDistance(Pin::HC_DOWN_TRIG, Pin::HC_DOWN_ECHO);

    // Obstacle danger evaluation (uses dynamic mode limit)
    frontDanger = (frontCM > 0 && frontCM < activeFrontLimitCm);
    downDanger = (downCM > DOWN_LIMIT_CM);

    // Average several samples and require consecutive confirmations to
    // reject electrical noise from the exposed water traces.
    waterADC = readWaterAdcAverage();
    updateWaterDetection(waterADC);
  }

  // 4. Local Buzzer Control (Transistor switch: digitalWrite HIGH/LOW)
  bool buzzerActive = false;
  if (safety.isEmergency()) {
    // SOS Rescue Alarm or Suspected Fall Alert -> Continuous Loud Tone
    buzzerActive = true;
  } else if (reassuranceActive) {
    // Caregiver ACK Reassurance -> 3 calm long pulses (600ms ON / 400ms OFF)
    const uint32_t elapsed = now - reassuranceStartMs;
    buzzerActive = (elapsed < 3000) && ((elapsed % 1000) < 600);
  } else if (findActive) {
    // Find My Cane -> distinctive double-beep every second
    const uint32_t phase = now % 1000;
    buzzerActive = (phase < 130) || (phase >= 230 && phase < 360);
  } else if (safety.isFallWarning()) {
    // Fall warning -> 100ms ON / 100ms OFF for up to 10 seconds.
    buzzerActive = ((now % 200) < 100);
  } else if ((frontDanger || downDanger) && obstacleBuzzerEnabled) {
    // Obstacle danger -> 100ms ON / 100ms OFF (suppressed in INDOOR/SILENT mode).
    buzzerActive = ((now % 200) < 100);
  } else {
    buzzerActive = false;
  }
  digitalWrite(Pin::BUZZER_DRIVER, buzzerActive ? HIGH : LOW);

  // Motor: continuous for SOS/fall warning, 3 long reassurance pulses, gentle find pulse, 1s ON / 3s OFF for obstacles.
  if (safety.isEmergency() || safety.isFallWarning()) {
    motorActive = true;
  } else if (reassuranceActive) {
    const uint32_t elapsed = now - reassuranceStartMs;
    motorActive = (elapsed < 3000) && ((elapsed % 1000) < 600);
  } else if (findActive) {
    motorActive = ((now % 1000) < 350);
  } else if (frontDanger || downDanger) {
    motorActive = (now % MOTOR_OBSTACLE_CYCLE_MS) < MOTOR_OBSTACLE_ON_MS;
  } else {
    motorActive = false;
  }
  digitalWrite(Pin::MOTOR_DRIVER, motorActive ? HIGH : LOW);

  // 5. Wi-Fi and MQTT Maintenance
  const bool wifiConnected = (WiFi.status() == WL_CONNECTED);
  static bool wasWifiConnected = false;
  if (wifiConnected && !wasWifiConnected) {
    Serial.printf("[WIFI] Connected! IP: %s\n", WiFi.localIP().toString().c_str());
#if ENABLE_V5_PROTOCOL
    // Starts SNTP asynchronously. Until UTC is valid, command expiry checks
    // fail closed and no caregiver action is applied.
    configTime(0, 0, "pool.ntp.org");
#endif
  } else if (!wifiConnected && wasWifiConnected) {
    Serial.println("[WIFI] Disconnected!");
  }
  wasWifiConnected = wifiConnected;

  if (!wifiConnected) {
    ensureWifi(now);
  } else {
    ensureMqtt(now);
    if (mqtt.connected()) {
      // parseMessage() calls poll() internally. Calling poll() first would
      // leave the packet in the read state and the second call would discard it.
      handleMqttCommand(now);
      publishTelemetry(now);
    }
  }

  // 6. Publish Safety Events (QoS 1)
  publishSafetyEvents();
#if ENABLE_V5_PROTOCOL && ENABLE_VOICE_MOCK
  voiceManager.tick(now);
#endif

  // 7. Serial Diagnostics
  if (now - lastSerialLog >= SERIAL_LOG_INTERVAL_MS) {
    lastSerialLog = now;
    const uint32_t gpsChars = gps.charsProcessed();
    const uint32_t gpsFixSentences = gps.sentencesWithFix();
    const uint32_t gpsSatellites = gps.satellites.isValid() ? gps.satellites.value() : 0;
    Serial.printf("[STATUS] Front: %.1f cm (D:%s) | Down: %.1f cm (D:%s) | Tilt: %.1f deg | Accel: %.2f,%.2f,%.2f | MPU:%s | WaterADC: %d | LDR: %d | GPS:%s | Motor:%s | Fall: %s | Rescue: %s | Buzzer: %s | MQTT: %s\n",
                  frontCM, frontDanger ? "YES" : "NO",
                  downCM, downDanger ? "YES" : "NO",
                  tiltAngle, lastAccelX, lastAccelY, lastAccelZ, mpuOK ? "OK" : "ERR", waterADC, isDark ? 1 : 0,
                  hasFreshGpsFix() ? "FIX" : "NOFIX", motorActive ? "ON" : "OFF",
                  safety.isFallAlarm() ? "ACTIVE" : "IDLE",
                  safety.isRescueAlarm() ? "ACTIVE" : "IDLE",
                  buzzerActive ? "ON" : "OFF",
                  mqtt.connected() ? "ONLINE" : "OFFLINE");
    Serial.printf("[GPS] chars=%lu (+%lu) fix_sentences=%lu satellites=%lu valid=%s age_ms=%lu\n",
                  static_cast<unsigned long>(gpsChars),
                  static_cast<unsigned long>(gpsChars - lastGpsChars),
                  static_cast<unsigned long>(gpsFixSentences),
                  static_cast<unsigned long>(gpsSatellites),
                  gps.location.isValid() ? "YES" : "NO",
                  gps.location.isValid() ? static_cast<unsigned long>(gps.location.age()) : 0UL);
    lastGpsChars = gpsChars;
  }

  delay(5);
}
