#pragma once

#include <stdint.h>
#include <stddef.h>

enum class SafetyEventType : uint8_t {
  NONE, SOS, CANE_FALL_ALERT, CANCEL
};

struct SafetyEvent {
  SafetyEventType type = SafetyEventType::NONE;
  uint32_t occurredAtMs = 0;
};

/**
 * @brief Safety state machine conforming strictly to tested Smart Cane V2 logic.
 * Handles SOS button (3s hold for SOS, short press to cancel)
 * and tilt-based fall alert (near 90 deg for 10s, unlatched below 45 deg).
 */
class SafetyModule {
 public:
  static constexpr uint32_t BUTTON_DEBOUNCE_MS = 40;
  static constexpr uint32_t SOS_HOLD_MS = 3000;
  static constexpr uint32_t FALL_TIME_MS = 10000;
  static constexpr float FALL_ANGLE = 70.0f;
  static constexpr float RESET_ANGLE = 45.0f;

  // GPIO13 is configured with INPUT_PULLUP in main.cpp. The button is
  // therefore active-low: HIGH means released and LOW means pressed.
  void begin(bool rawButtonLevel, uint32_t nowMs);
  void update(bool rawButtonLevel, float tiltDegrees, uint32_t nowMs);
  void cancel(uint32_t nowMs);

  bool isFallAlarm() const { return fallAlarm_; }
  bool isFallWarning() const {
    return fallTracking_ && !fallAlarm_ && !rescueAlarm_;
  }
  bool isRescueAlarm() const { return rescueAlarm_; }
  bool isEmergency() const { return fallAlarm_ || rescueAlarm_; }
  uint32_t fallWarningRemainingMs(uint32_t nowMs) const;

  bool popEvent(SafetyEvent& event);
  bool peekEvent(SafetyEvent& event) const;
  size_t queuedEventCount() const;

 private:
  void emit(SafetyEventType type, uint32_t nowMs);

  bool initialized_ = false;

  // SOS button state machine
  bool rawPinLow_ = false;
  static constexpr bool IDLE_BUTTON_LEVEL = true;
  bool idleButtonLevel_ = IDLE_BUTTON_LEVEL;
  bool buttonPressed_ = false;
  bool lastRawPinLow_ = false;
  uint32_t lastDebounceMs_ = 0;
  uint32_t pressStartMs_ = 0;
  bool longPressHandled_ = false;
  bool cancelPressPending_ = false;

  // Fall detection state
  bool fallAlarm_ = false;
  bool rescueAlarm_ = false;
  bool fallAcknowledged_ = false;
  bool fallTracking_ = false;
  uint32_t fallStartMs_ = 0;

  // Event queue
  static constexpr size_t MAX_EVENTS = 10;
  SafetyEvent eventQueue_[MAX_EVENTS];
  size_t eventHead_ = 0;
  size_t eventTail_ = 0;
  size_t eventCount_ = 0;
};
