#pragma once
#include <stddef.h>
#include <stdint.h>

enum class VoiceClip : uint8_t { READY, OBSTACLE, GROUND, WATER, GPS_LOST,
    NETWORK_LOST, SOS_LOCAL, SOS_STORED, CAREGIVER_ACK, SOS_CANCEL, COUNT };
enum class VoiceResult : uint8_t { SIMULATED, QUEUED, UNAVAILABLE };

class IVoicePlayer {
 public:
  virtual ~IVoicePlayer() = default;
  // Must return quickly. PLAYED is deliberately absent until a real driver
  // can report physical playback completion.
  virtual VoiceResult start(VoiceClip clip) = 0;
};

class VoiceManager {
 public:
  explicit VoiceManager(IVoicePlayer& player) : player_(player) {}
  bool request(VoiceClip clip, uint32_t nowMs);
  VoiceResult tick(uint32_t nowMs);
  size_t pending() const { return count_; }
  static const char* name(VoiceClip clip);
 private:
  static constexpr size_t CAPACITY = 6;
  IVoicePlayer& player_;
  VoiceClip queue_[CAPACITY] = {};
  size_t count_ = 0;
  uint32_t lastStart_[static_cast<size_t>(VoiceClip::COUNT)] = {};
  bool started_[static_cast<size_t>(VoiceClip::COUNT)] = {};
};
