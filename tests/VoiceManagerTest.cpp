#include "VoiceManager.h"
#include <assert.h>
#include <vector>
#include <iostream>

class FakePlayer : public IVoicePlayer {
 public:
  std::vector<VoiceClip> played;
  VoiceResult result = VoiceResult::SIMULATED;
  VoiceResult start(VoiceClip clip) override { played.push_back(clip); return result; }
};

int main() {
  FakePlayer player;
  VoiceManager voice(player);
  assert(voice.request(VoiceClip::OBSTACLE, 100));
  assert(!voice.request(VoiceClip::OBSTACLE, 101));
  assert(voice.request(VoiceClip::SOS_LOCAL, 102));
  assert(voice.tick(103) == VoiceResult::SIMULATED);
  assert(player.played[0] == VoiceClip::SOS_LOCAL);
  assert(voice.tick(104) == VoiceResult::SIMULATED);
  assert(player.played[1] == VoiceClip::OBSTACLE);
  assert(!voice.request(VoiceClip::OBSTACLE, 200));
  assert(voice.request(VoiceClip::OBSTACLE, 9000));
  player.result = VoiceResult::UNAVAILABLE;
  assert(voice.tick(9001) == VoiceResult::UNAVAILABLE);
  assert(voice.request(VoiceClip::OBSTACLE, 9002));
  std::cout << "VoiceManager: priority, duplicate, cooldown, unavailable PASS\n";
}
