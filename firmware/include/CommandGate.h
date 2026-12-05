#pragma once
#include <stdint.h>
#include <string.h>

enum class CommandDecision { APPLIED, REJECTED, DUPLICATE };

// Software gate only. The caller is responsible for parsing ISO-8601 and for
// supplying a trusted UTC clock; a missing clock always rejects the command.
class CommandGate {
 public:
  CommandDecision check(const char* device, const char* expectedDevice,
                        const char* commandId, const char* targetEventId,
                        const char* storedSosId, const char* type,
                        int64_t issuedAt, int64_t expiresAt, int64_t nowUtc) {
    if (!device || !expectedDevice || !commandId || !targetEventId ||
        !storedSosId || !type || !commandId[0] || strlen(commandId) >= sizeof(lastId_) ||
        strcmp(device, expectedDevice) || strcmp(type, "CAREGIVER_ACK") ||
        !storedSosId[0] || strcmp(targetEventId, storedSosId) ||
        nowUtc < 1577836800 || issuedAt <= 0 || expiresAt <= issuedAt ||
        nowUtc < issuedAt - 60 || nowUtc >= expiresAt) return CommandDecision::REJECTED;
    if (!strcmp(commandId, lastId_)) return CommandDecision::DUPLICATE;
    strcpy(lastId_, commandId);
    return CommandDecision::APPLIED;
  }
 private:
  char lastId_[96] = {};
};
