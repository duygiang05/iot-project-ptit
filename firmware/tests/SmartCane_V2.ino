
#include <Wire.h>
#include <Adafruit_MPU6050.h>
#include <Adafruit_Sensor.h>
#include <math.h>

// ============ GPIO ============
#define FRONT_TRIG 25
#define FRONT_ECHO 26

#define DOWN_TRIG 18
#define DOWN_ECHO 19

#define MPU_SDA 21
#define MPU_SCL 22

#define SOS_PIN 13
#define BUZZER_PIN 14

#define WATER_PIN 35
#define LDR_PIN 34
#define LED_PIN 32

// ============ CONFIG ============
const float FRONT_LIMIT = 50.0f;
const float DOWN_LIMIT = 25.0f;

const float FALL_ANGLE = 65.0f;
const unsigned long FALL_TIME = 2000;
const unsigned long SOS_HOLD_TIME = 5000;

const unsigned long SENSOR_INTERVAL = 200;
const unsigned long DEBOUNCE_TIME = 40;

// ============ OBJECTS ============
Adafruit_MPU6050 mpu;
bool mpuOK = false;

// ============ SENSOR DATA ============
float frontCM = -1;
float downCM = -1;
float tilt = 0;

int waterADC = 0;

bool frontDanger = false;
bool downDanger = false;

// ============ ALARM ============
bool fallAlarm = false;
bool rescueAlarm = false;

// Khong bao lai cho den khi gay dung thang
bool fallAcknowledged = false;

unsigned long fallStart = 0;

// ============ BUTTON ============
bool buttonState = HIGH;
bool lastRawButton = HIGH;

unsigned long lastDebounce = 0;
unsigned long pressStart = 0;

bool longPressHandled = false;

// ============ TIMER ============
unsigned long lastSensorRead = 0;
unsigned long lastPrint = 0;

// ============ DISTANCE ============
float readDistance(int trig, int echo) {
  digitalWrite(trig, LOW);
  delayMicroseconds(2);

  digitalWrite(trig, HIGH);
  delayMicroseconds(10);
  digitalWrite(trig, LOW);

  unsigned long duration =
      pulseIn(echo, HIGH, 25000);

  if (duration == 0) return -1;

  float cm = duration * 0.0343f / 2.0f;

  if (cm < 2 || cm > 400) return -1;

  return cm;
}

// ============ SOS BUTTON ============
void updateButton(unsigned long now) {
  bool raw = digitalRead(SOS_PIN);

  if (raw != lastRawButton) {
    lastDebounce = now;
    lastRawButton = raw;
  }

  if (now - lastDebounce >= DEBOUNCE_TIME &&
      raw != buttonState) {

    buttonState = raw;

    if (buttonState == LOW) {
      // Bat dau nhan
      pressStart = now;
      longPressHandled = false;

    } else {
      // Tha nut
      if (!longPressHandled) {
        if (fallAlarm || rescueAlarm) {
          fallAlarm = false;
          rescueAlarm = false;
          fallAcknowledged = true;

          Serial.println("[SOS] ALARM CANCELLED");
        }
      }
    }
  }

  // Nhan giu 5 giay: kich hoat cuu ho
  if (buttonState == LOW &&
      !longPressHandled &&
      now - pressStart >= SOS_HOLD_TIME) {

    longPressHandled = true;

    rescueAlarm = true;
    fallAlarm = false;

    Serial.println("[SOS] RESCUE ACTIVATED");
  }
}

// ============ FALL DETECTION ============
void updateFall(unsigned long now) {
  if (!mpuOK) return;

  sensors_event_t a, g, temp;
  mpu.getEvent(&a, &g, &temp);

  float ax = a.acceleration.x;
  float ay = a.acceleration.y;
  float az = a.acceleration.z;

  float magnitude =
      sqrtf(ax * ax + ay * ay + az * az);

  if (magnitude < 0.01f) return;

  float ratio = constrain(
    az / magnitude,
    -1.0f,
    1.0f
  );

  tilt = acosf(ratio) * 180.0f / PI;

  // Gay tro lai thang dung
  if (tilt < 45.0f) {
    fallStart = 0;
    fallAcknowledged = false;
    return;
  }

  if (tilt >= FALL_ANGLE &&
      !fallAcknowledged &&
      !fallAlarm &&
      !rescueAlarm) {

    if (fallStart == 0) {
      fallStart = now;
    }

    if (now - fallStart >= FALL_TIME) {
      fallAlarm = true;
      Serial.println("[FALL] DETECTED!");
    }
  } else if (tilt < FALL_ANGLE) {
    fallStart = 0;
  }
}

// ============ SETUP ============
void setup() {
  Serial.begin(115200);

  pinMode(FRONT_TRIG, OUTPUT);
  pinMode(FRONT_ECHO, INPUT);

  pinMode(DOWN_TRIG, OUTPUT);
  pinMode(DOWN_ECHO, INPUT);

  digitalWrite(FRONT_TRIG, LOW);
  digitalWrite(DOWN_TRIG, LOW);

  pinMode(SOS_PIN, INPUT_PULLUP);
  pinMode(BUZZER_PIN, OUTPUT);

  pinMode(LDR_PIN, INPUT);
  pinMode(LED_PIN, OUTPUT);
  pinMode(WATER_PIN, INPUT);

  digitalWrite(BUZZER_PIN, LOW);
  digitalWrite(LED_PIN, LOW);

  Wire.begin(MPU_SDA, MPU_SCL);

  mpuOK = mpu.begin();

  Serial.println("===== SMART CANE V2 =====");
  Serial.println(mpuOK ? "MPU OK" : "MPU ERROR");
}

// ============ LOOP ============
void loop() {
  unsigned long now = millis();

  // 1. Nut SOS
  updateButton(now);

  // 2. LED theo anh sang
  bool dark = digitalRead(LDR_PIN) == HIGH;
  digitalWrite(LED_PIN, dark ? HIGH : LOW);

  // 3. Cam bien
  if (now - lastSensorRead >= SENSOR_INTERVAL) {
    lastSensorRead = now;

    frontCM = readDistance(
      FRONT_TRIG, FRONT_ECHO
    );

    delay(60);

    downCM = readDistance(
      DOWN_TRIG, DOWN_ECHO
    );

    frontDanger =
      frontCM > 0 && frontCM < FRONT_LIMIT;

    downDanger =
      downCM > DOWN_LIMIT;

    waterADC = analogRead(WATER_PIN);

    updateFall(millis());
  }

  // 4. Dieu khien coi
  bool buzzerOn = false;

  if (fallAlarm || rescueAlarm) {
    // Bao nga / cuu ho: keu lien tuc
    buzzerOn = true;

  } else if (frontDanger || downDanger) {
    // 1 giay keu, 1 giay nghi
    buzzerOn = (millis() % 2000) < 1000;
  }

  digitalWrite(
    BUZZER_PIN,
    buzzerOn ? HIGH : LOW
  );

  // 5. Serial Monitor
  if (millis() - lastPrint >= 1000) {
    lastPrint = millis();

    Serial.println();
    Serial.println("======= SMART CANE V2 =======");

    Serial.print("FRONT: ");
    Serial.println(frontCM);

    Serial.print("DOWN: ");
    Serial.println(downCM);

    Serial.print("FRONT WARNING: ");
    Serial.println(frontDanger ? "YES" : "NO");

    Serial.print("DOWN WARNING: ");
    Serial.println(downDanger ? "YES" : "NO");

    Serial.print("TILT: ");
    Serial.println(tilt);

    Serial.print("WATER ADC: ");
    Serial.println(waterADC);

    Serial.print("FALL: ");
    Serial.println(fallAlarm ? "ACTIVE" : "IDLE");

    Serial.print("RESCUE: ");
    Serial.println(rescueAlarm ? "ACTIVE" : "IDLE");

    Serial.println("=============================");
  }

  delay(5);
}
