#include "CommandGate.h"
#include <assert.h>
#include <iostream>

int main() {
  CommandGate gate;
  auto check = [&](const char* device, const char* id, const char* target,
                   const char* type, int64_t now) {
    return gate.check(device, "cane-01", id, target, "sos-1", type,
                      1800000000, 1800000300, now);
  };
  assert(check("other", "cmd-1", "sos-1", "CAREGIVER_ACK", 1800000001) == CommandDecision::REJECTED);
  assert(check("cane-01", "cmd-1", "other", "CAREGIVER_ACK", 1800000001) == CommandDecision::REJECTED);
  assert(check("cane-01", "cmd-1", "sos-1", "CANCEL_SOS", 1800000001) == CommandDecision::REJECTED);
  assert(check("cane-01", "cmd-1", "sos-1", "CAREGIVER_ACK", 0) == CommandDecision::REJECTED);
  assert(check("cane-01", "cmd-1", "sos-1", "CAREGIVER_ACK", 1800000300) == CommandDecision::REJECTED);
  assert(check("cane-01", "cmd-1", "sos-1", "CAREGIVER_ACK", 1800000001) == CommandDecision::APPLIED);
  assert(check("cane-01", "cmd-1", "sos-1", "CAREGIVER_ACK", 1800000002) == CommandDecision::DUPLICATE);
  std::cout << "CommandGate: target, type, clock, expiry, duplicate PASS\n";
}
