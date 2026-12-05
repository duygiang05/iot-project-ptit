#include "OfflineEventQueue.h"

#include <string.h>

static uint32_t hashBytes(uint32_t value, const void* bytes, size_t length) {
  const uint8_t* data = static_cast<const uint8_t*>(bytes);
  for (size_t i = 0; i < length; ++i) value = (value ^ data[i]) * 16777619u;
  return value;
}

uint32_t OfflineEventQueue::checksum(const PendingEvent& event) {
  uint32_t value = 2166136261u;
  value = hashBytes(value, &event.magic, sizeof(event.magic));
  value = hashBytes(value, &event.version, sizeof(event.version));
  value = hashBytes(value, &event.sequence, sizeof(event.sequence));
  value = hashBytes(value, event.eventId, sizeof(event.eventId));
  return hashBytes(value, event.payload, sizeof(event.payload));
}

void OfflineEventQueue::recover() {
  count_ = 0;
  nextSequence_ = 1;
  degraded_ = false;
  for (size_t i = 0; i < CAPACITY; ++i) {
    occupied_[i] = false;
    PendingEvent item;
    if (!store_.read(i, item)) continue;
    if (item.magic != 0x53433545 || item.version != 1 ||
        !memchr(item.eventId, 0, sizeof(item.eventId)) ||
        !memchr(item.payload, 0, sizeof(item.payload)) ||
        item.checksum != checksum(item)) {
      degraded_ = true;
      continue;
    }
    entries_[i] = item;
    occupied_[i] = true;
    ++count_;
    if (item.sequence >= nextSequence_) nextSequence_ = item.sequence + 1;
  }
}

bool OfflineEventQueue::enqueue(const char* eventId, const char* payload) {
  if (!eventId || !payload || !eventId[0] ||
      strlen(eventId) >= sizeof(PendingEvent::eventId) ||
      strlen(payload) >= sizeof(PendingEvent::payload) || count_ >= CAPACITY) {
    degraded_ = true;
    return false;
  }
  for (size_t i = 0; i < CAPACITY; ++i) {
    if (!occupied_[i]) {
      PendingEvent item;
      item.sequence = nextSequence_;
      strcpy(item.eventId, eventId);
      strcpy(item.payload, payload);
      item.checksum = checksum(item);
      if (!store_.write(i, item)) { degraded_ = true; return false; }
      entries_[i] = item;
      occupied_[i] = true;
      ++count_;
      ++nextSequence_;
      return true;
    }
  }
  degraded_ = true;
  return false;
}

const PendingEvent* OfflineEventQueue::next() const {
  const PendingEvent* oldest = nullptr;
  for (size_t i = 0; i < CAPACITY; ++i)
    if (occupied_[i] && (!oldest || entries_[i].sequence < oldest->sequence))
      oldest = &entries_[i];
  return oldest;
}

const PendingEvent* OfflineEventQueue::atOffset(size_t offset) const {
  if (!count_) return nullptr;
  // A tiny bounded queue makes this stable ordering scan inexpensive.
  uint32_t floor = 0;
  const PendingEvent* found = nullptr;
  for (size_t step = 0; step <= offset % count_; ++step) {
    found = nullptr;
    for (size_t i = 0; i < CAPACITY; ++i)
      if (occupied_[i] && entries_[i].sequence > floor &&
          (!found || entries_[i].sequence < found->sequence)) found = &entries_[i];
    if (!found) return next();
    floor = found->sequence;
  }
  return found;
}

bool OfflineEventQueue::acknowledge(const char* deviceId, const char* expectedDeviceId,
                                     const char* eventId, const char* status) {
  if (!deviceId || !expectedDeviceId || !eventId || !status ||
      strcmp(deviceId, expectedDeviceId) || strcmp(status, "STORED")) return false;
  for (size_t i = 0; i < CAPACITY; ++i) {
    if (occupied_[i] && !strcmp(entries_[i].eventId, eventId)) {
      if (!store_.erase(i)) { degraded_ = true; return false; }
      occupied_[i] = false;
      --count_;
      return true;
    }
  }
  return false;
}
