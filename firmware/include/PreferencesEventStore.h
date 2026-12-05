#pragma once

#include <Preferences.h>
#include "OfflineEventQueue.h"

class PreferencesEventStore : public IEventStore {
 public:
  bool begin() { return prefs_.begin("sc-v5-events", false); }
  bool read(size_t slot, PendingEvent& event) override {
    char key[8]; keyFor(slot, key);
    if (prefs_.getBytesLength(key) != sizeof(event)) return false;
    return prefs_.getBytes(key, &event, sizeof(event)) == sizeof(event);
  }
  bool write(size_t slot, const PendingEvent& event) override {
    char key[8]; keyFor(slot, key);
    return prefs_.putBytes(key, &event, sizeof(event)) == sizeof(event);
  }
  bool erase(size_t slot) override {
    char key[8]; keyFor(slot, key);
    return prefs_.remove(key);
  }
 private:
  static void keyFor(size_t slot, char* out) {
    out[0] = 'e'; out[1] = static_cast<char>('0' + slot); out[2] = 0;
  }
  Preferences prefs_;
};
