#include "VoiceManager.h"

static uint8_t priority(VoiceClip clip) {
  switch (clip) {
    case VoiceClip::SOS_LOCAL: return 100;
    case VoiceClip::CAREGIVER_ACK: return 90;
    case VoiceClip::SOS_STORED: return 80;
    case VoiceClip::SOS_CANCEL: return 70;
    case VoiceClip::OBSTACLE: case VoiceClip::GROUND: return 25;
    default: return 10;
  }
}

static uint32_t cooldown(VoiceClip clip) {
  switch (clip) {
    case VoiceClip::OBSTACLE: case VoiceClip::GROUND: return 8000;
    case VoiceClip::SOS_LOCAL: case VoiceClip::SOS_STORED:
    case VoiceClip::CAREGIVER_ACK: return 2000;
    default: return 10000;
  }
}

const char* VoiceManager::name(VoiceClip clip) {
  switch (clip) {
    case VoiceClip::READY: return "READY";
    case VoiceClip::OBSTACLE: return "OBSTACLE";
    case VoiceClip::GROUND: return "GROUND";
    case VoiceClip::WATER: return "WATER";
    case VoiceClip::GPS_LOST: return "GPS_LOST";
    case VoiceClip::NETWORK_LOST: return "NETWORK_LOST";
    case VoiceClip::SOS_LOCAL: return "SOS_LOCAL";
    case VoiceClip::SOS_STORED: return "SOS_STORED";
    case VoiceClip::CAREGIVER_ACK: return "CAREGIVER_ACK";
    case VoiceClip::SOS_CANCEL: return "SOS_CANCEL";
    default: return "UNKNOWN";
  }
}

bool VoiceManager::request(VoiceClip clip, uint32_t nowMs) {
  const size_t index = static_cast<size_t>(clip);
  if (index >= static_cast<size_t>(VoiceClip::COUNT) ||
      (started_[index] && nowMs - lastStart_[index] < cooldown(clip))) return false;
  for (size_t i = 0; i < count_; ++i) if (queue_[i] == clip) return false;
  if (count_ == CAPACITY) {
    size_t least = 0;
    for (size_t i = 1; i < count_; ++i)
      if (priority(queue_[i]) < priority(queue_[least])) least = i;
    if (priority(clip) <= priority(queue_[least])) return false;
    queue_[least] = clip;
  } else queue_[count_++] = clip;
  return true;
}

VoiceResult VoiceManager::tick(uint32_t nowMs) {
  if (!count_) return VoiceResult::UNAVAILABLE;
  size_t highest = 0;
  for (size_t i = 1; i < count_; ++i)
    if (priority(queue_[i]) > priority(queue_[highest])) highest = i;
  const VoiceClip clip = queue_[highest];
  for (size_t i = highest + 1; i < count_; ++i) queue_[i - 1] = queue_[i];
  --count_;
  const VoiceResult result = player_.start(clip);
  if (result != VoiceResult::UNAVAILABLE) {
    const size_t index = static_cast<size_t>(clip);
    started_[index] = true;
    lastStart_[index] = nowMs;
  }
  return result;
}
