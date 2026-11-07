#include "SafetyModule.h"

void SafetyModule::begin(bool rawPinLow, uint32_t nowMs) {
  initialized_ = true;
  rawPinLow_ = lastRawPinLow_ = rawPinLow;
  buttonPressed_ = rawPinLow;
  lastDebounceMs_ = nowMs;
  pressStartMs_ = nowMs;
  longPressHandled_ = false;

  fallAlarm_ = false;
  rescueAlarm_ = false;
  fallAcknowledged_ = false;
  fallStartMs_ = 0;

  eventHead_ = 0;
  eventTail_ = 0;
  eventCount_ = 0;
}

void SafetyModule::emit(SafetyEventType type, uint32_t nowMs) {
  if (eventCount_ >= MAX_EVENTS) {
    // Drop oldest to avoid overflow
    eventHead_ = (eventHead_ + 1) % MAX_EVENTS;
    eventCount_--;
  }
  eventQueue_[eventTail_] = {type, nowMs};
  eventTail_ = (eventTail_ + 1) % MAX_EVENTS;
  eventCount_++;
}

bool SafetyModule::popEvent(SafetyEvent& event) {
  if (eventCount_ == 0) return false;
  event = eventQueue_[eventHead_];
  eventHead_ = (eventHead_ + 1) % MAX_EVENTS;
  eventCount_--;
  return true;
}

size_t SafetyModule::queuedEventCount() const {
  return eventCount_;
}

void SafetyModule::update(bool rawPinLow, float tiltDegrees, uint32_t nowMs) {
  if (!initialized_) {
    begin(rawPinLow, nowMs);
  }

  // 1. Debounce and Button State Machine (V2 logic: LOW = pressed)
  if (rawPinLow != lastRawPinLow_) {
    lastDebounceMs_ = nowMs;
    lastRawPinLow_ = rawPinLow;
  }

  if (nowMs - lastDebounceMs_ >= BUTTON_DEBOUNCE_MS) {
    if (rawPinLow != buttonPressed_) {
      buttonPressed_ = rawPinLow;

      if (buttonPressed_) {
        // Just pressed
        pressStartMs_ = nowMs;
        longPressHandled_ = false;
      } else {
        // Just released
        if (!longPressHandled_) {
          if (fallAlarm_ || rescueAlarm_) {
            fallAlarm_ = false;
            rescueAlarm_ = false;
            fallAcknowledged_ = true;
            emit(SafetyEventType::CANCEL, nowMs);
          }
        }
      }
    }
  }

  // Long press check (>= 5000ms hold -> RESCUE SOS)
  if (buttonPressed_ && !longPressHandled_ && (nowMs - pressStartMs_ >= SOS_HOLD_MS)) {
    longPressHandled_ = true;
    rescueAlarm_ = true;
    fallAlarm_ = false;
    emit(SafetyEventType::SOS, nowMs);
  }

  // 2. Fall Detection State Machine (V2 logic)
  // Cane returns upright (< 45 deg) -> unlatch
  if (tiltDegrees < RESET_ANGLE) {
    fallStartMs_ = 0;
    fallAcknowledged_ = false;
  } else if (tiltDegrees >= FALL_ANGLE && !fallAcknowledged_ && !fallAlarm_ && !rescueAlarm_) {
    if (fallStartMs_ == 0) {
      fallStartMs_ = nowMs;
    }
    if (nowMs - fallStartMs_ >= FALL_TIME_MS) {
      fallAlarm_ = true;
      emit(SafetyEventType::CANE_FALL_ALERT, nowMs);
    }
  } else if (tiltDegrees < FALL_ANGLE && !fallAlarm_) {
    fallStartMs_ = 0;
  }
}
