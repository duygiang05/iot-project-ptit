#pragma once

#include <stddef.h>
#include <stdint.h>

// Persistent records are intentionally small. A storage adapter must commit one
// slot atomically before enqueue() returns true. A failed write leaves the
// SafetyModule event in RAM for another attempt.
struct PendingEvent {
  uint32_t magic = 0x53433545;
  uint32_t version = 1;
  uint32_t sequence = 0;
  uint32_t checksum = 0;
  char eventId[80] = {};
  char payload[384] = {};
};

class IEventStore {
 public:
  virtual ~IEventStore() = default;
  virtual bool read(size_t slot, PendingEvent& event) = 0;
  virtual bool write(size_t slot, const PendingEvent& event) = 0;
  virtual bool erase(size_t slot) = 0;
};

class OfflineEventQueue {
 public:
  static constexpr size_t CAPACITY = 8;
  explicit OfflineEventQueue(IEventStore& store) : store_(store) {}
  void recover();
  bool enqueue(const char* eventId, const char* payload);
  bool acknowledge(const char* deviceId, const char* expectedDeviceId,
                   const char* eventId, const char* status);
  const PendingEvent* next() const;
  const PendingEvent* atOffset(size_t offset) const;
  size_t size() const { return count_; }
  bool degraded() const { return degraded_; }
  static uint32_t checksum(const PendingEvent& event);

 private:
  IEventStore& store_;
  PendingEvent entries_[CAPACITY] = {};
  bool occupied_[CAPACITY] = {};
  size_t count_ = 0;
  uint32_t nextSequence_ = 1;
  bool degraded_ = false;
};
