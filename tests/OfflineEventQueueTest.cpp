#include "OfflineEventQueue.h"
#include <assert.h>
#include <string.h>
#include <iostream>

class MemoryStore : public IEventStore {
 public:
  PendingEvent entries[OfflineEventQueue::CAPACITY] = {};
  bool occupied[OfflineEventQueue::CAPACITY] = {};
  bool failWrite = false;
  bool failErase = false;
  bool read(size_t slot, PendingEvent& event) override {
    if (!occupied[slot]) return false;
    event = entries[slot]; return true;
  }
  bool write(size_t slot, const PendingEvent& event) override {
    if (failWrite) return false;
    entries[slot] = event; occupied[slot] = true; return true;
  }
  bool erase(size_t slot) override {
    if (failErase) return false;
    occupied[slot] = false; return true;
  }
};

int main() {
  MemoryStore store;
  OfflineEventQueue queue(store);
  queue.recover();
  assert(queue.enqueue("event-1", "{\"latitude\":null}"));
  assert(queue.enqueue("event-2", "{\"latitude\":10.0}"));
  assert(queue.size() == 2);
  assert(!strcmp(queue.next()->eventId, "event-1"));
  assert(!strcmp(queue.atOffset(1)->eventId, "event-2"));
  assert(!queue.acknowledge("other", "cane-01", "event-1", "STORED"));
  assert(!queue.acknowledge("cane-01", "cane-01", "event-1", "PUBLISHED"));
  assert(queue.size() == 2);

  // Reboot and lost ACK: the persisted ID and original GPS snapshot survive.
  OfflineEventQueue rebooted(store);
  rebooted.recover();
  assert(rebooted.size() == 2);
  assert(!strcmp(rebooted.next()->payload, "{\"latitude\":null}"));
  store.failErase = true;
  assert(!rebooted.acknowledge("cane-01", "cane-01", "event-1", "STORED"));
  assert(rebooted.size() == 2);
  store.failErase = false;
  assert(rebooted.acknowledge("cane-01", "cane-01", "event-1", "STORED"));
  assert(!rebooted.acknowledge("cane-01", "cane-01", "event-1", "STORED"));
  assert(!strcmp(rebooted.next()->eventId, "event-2"));

  store.failWrite = true;
  assert(!rebooted.enqueue("event-3", "{}"));
  assert(rebooted.degraded());
  assert(rebooted.size() == 1);
  store.failWrite = false;
  for (int i = 0; i < 7; ++i) {
    char id[20]; snprintf(id, sizeof(id), "fill-%d", i);
    assert(rebooted.enqueue(id, "{}"));
  }
  assert(!rebooted.enqueue("overflow", "{}"));
  store.entries[1].payload[0] = '!';
  OfflineEventQueue corrupt(store);
  corrupt.recover();
  assert(corrupt.degraded());
  assert(corrupt.size() == 7);
  std::cout << "OfflineEventQueue: stable retry, reboot, ACK, storage failures, capacity, checksum PASS\n";
}
