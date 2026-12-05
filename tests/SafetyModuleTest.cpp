#include <cassert>
#include <iostream>
#include "SafetyModule.h"

static void pop(SafetyModule& module, SafetyEventType type) {
  SafetyEvent event;
  assert(module.popEvent(event));
  assert(event.type == type);
}

static void testSosAndSeparateCancelPress() {
  SafetyModule module;
  module.begin(true, 0);                 // INPUT_PULLUP: HIGH = released
  module.update(false, 0, 100);
  module.update(false, 0, 140);         // debounced
  module.update(false, 0, 3139);
  assert(module.queuedEventCount() == 0);
  module.update(false, 0, 3140);        // 3 second hold
  assert(module.isRescueAlarm());
  pop(module, SafetyEventType::SOS);
  module.update(true, 0, 3200);         // same release cannot cancel
  module.update(true, 0, 3240);
  assert(module.isRescueAlarm());
  module.update(false, 0, 3400);
  module.update(false, 0, 3440);
  module.update(true, 0, 3500);
  module.update(true, 0, 3540);
  assert(!module.isRescueAlarm());
  pop(module, SafetyEventType::CANCEL);
}

static void testFallEscalatesAfterTenSeconds() {
  SafetyModule module;
  module.begin(true, 0);
  module.update(true, 70, 100);
  assert(module.isFallWarning());
  assert(module.fallWarningRemainingMs(100) == 10000);
  module.update(true, 70, 10099);
  assert(module.queuedEventCount() == 0);
  module.update(true, 70, 10100);
  assert(module.isRescueAlarm());
  pop(module, SafetyEventType::CANE_FALL_ALERT);
  pop(module, SafetyEventType::SOS);
}

static void testTiltResetStopsCountdown() {
  SafetyModule module;
  module.begin(true, 0);
  module.update(true, 70, 100);
  module.update(true, 20, 5000);
  assert(!module.isFallWarning());
  module.update(true, 70, 6000);
  module.update(true, 70, 10000);
  assert(module.queuedEventCount() == 0);
}

int main() {
  testSosAndSeparateCancelPress();
  testFallEscalatesAfterTenSeconds();
  testTiltResetStopsCountdown();
  std::cout << "SafetyModule native tests: 3 passed\n";
}
