#include "SafetyModule.h"

void SafetyModule::begin(bool rawButtonLevel, uint32_t nowMs) {
  initialized_ = true;
  rawPinLow_ = lastRawPinLow_ = rawButtonLevel;
  // Do not infer the idle level from the boot sample. With INPUT_PULLUP,
  // a boot-time LOW can be caused by a held button or a transient and would
  // otherwise make every later press invisible.
  idleButtonLevel_ = IDLE_BUTTON_LEVEL;
  buttonPressed_ = false;
  lastDebounceMs_ = nowMs;
  pressStartMs_ = nowMs;
  longPressHandled_ = false;
  cancelPressPending_ = false;

  fallAlarm_ = false;
  rescueAlarm_ = false;
  fallAcknowledged_ = false;
  fallTracking_ = false;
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

bool SafetyModule::peekEvent(SafetyEvent& event) const {
  if (eventCount_ == 0) return false;
  event = eventQueue_[eventHead_];
  return true;
}

size_t SafetyModule::queuedEventCount() const {
  return eventCount_;
}

void SafetyModule::cancel(uint32_t nowMs) {
  if (!fallAlarm_ && !rescueAlarm_ && !isFallWarning()) return;
  fallAlarm_ = false;
  rescueAlarm_ = false;
  // If the cane is still tilted, the next update immediately starts a new
  // 10-second warning countdown instead of permanently suppressing it.
  fallAcknowledged_ = false;
  fallTracking_ = false;
  fallStartMs_ = 0;
  cancelPressPending_ = false;
  longPressHandled_ = true;
  emit(SafetyEventType::CANCEL, nowMs);
}

void SafetyModule::update(bool rawButtonLevel, float tiltDegrees, uint32_t nowMs) {
  if (!initialized_) {
    begin(rawButtonLevel, nowMs);
  }

  // 1. Debounce and Button State Machine (V2 logic: LOW = pressed)
  if (rawButtonLevel != lastRawPinLow_) {
    lastDebounceMs_ = nowMs;
    lastRawPinLow_ = rawButtonLevel;
  }

  if (nowMs - lastDebounceMs_ >= BUTTON_DEBOUNCE_MS) {
    const bool pressed = rawButtonLevel != idleButtonLevel_;
    if (pressed != buttonPressed_) {
      buttonPressed_ = pressed;

      if (buttonPressed_) {
        // Just pressed
        pressStartMs_ = nowMs;
        longPressHandled_ = false;
        cancelPressPending_ = fallAlarm_ || rescueAlarm_ || isFallWarning();
      } else {
        // Just released
        // The press that reaches the SOS hold time only activates SOS.
        // A separate press/release cycle is required to cancel it.
        if (cancelPressPending_ && (fallAlarm_ || rescueAlarm_ || isFallWarning())) {
          cancel(nowMs);
        }
        cancelPressPending_ = false;
      }
    }
  }

  // Long press check (>= 3000ms hold -> RESCUE SOS)
  if (buttonPressed_ && !cancelPressPending_ && !longPressHandled_ && (nowMs - pressStartMs_ >= SOS_HOLD_MS)) {
    longPressHandled_ = true;
    rescueAlarm_ = true;
    fallAlarm_ = false;
    emit(SafetyEventType::SOS, nowMs);
  }

  // 2. Fall Detection: >=70 degrees continuously for 10 seconds.
  // Returning below 45 degrees clears the acknowledgement and arms it again.
  if (tiltDegrees < RESET_ANGLE) {
    fallTracking_ = false;
    fallStartMs_ = 0;
    fallAcknowledged_ = false;
  } else if (tiltDegrees >= FALL_ANGLE && !fallAcknowledged_ && !fallAlarm_ && !rescueAlarm_) {
    if (!fallTracking_) {
      fallTracking_ = true;
      fallStartMs_ = nowMs;
    }
    if (nowMs - fallStartMs_ >= FALL_TIME_MS) {
      fallAlarm_ = true;
      emit(SafetyEventType::CANE_FALL_ALERT, nowMs);
      // Escalate an uncorrected fall warning to the same SOS state as the
      // physical SOS button. This keeps local alarms and backend state aligned.
      fallAlarm_ = false;
      rescueAlarm_ = true;
      emit(SafetyEventType::SOS, nowMs);
    }
  } else if (tiltDegrees < FALL_ANGLE && !fallAlarm_) {
    fallTracking_ = false;
    // Re-arm after the cane has been corrected below the warning threshold.
    fallAcknowledged_ = false;
    fallStartMs_ = 0;
  }
}

uint32_t SafetyModule::fallWarningRemainingMs(uint32_t nowMs) const {
  if (!isFallWarning()) return 0;
  const uint32_t elapsed = nowMs - fallStartMs_;
  return elapsed >= FALL_TIME_MS ? 0 : FALL_TIME_MS - elapsed;
}
