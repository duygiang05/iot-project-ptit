#pragma once
#include <stdint.h>

enum class NetworkState : uint8_t {
  DISCONNECTED, WIFI_CONNECTING, WIFI_ONLINE, LTE_CONNECTING, LTE_ONLINE, BACKOFF
};
enum class NetworkAction : uint8_t { NONE, TRY_WIFI, TRY_LTE };

// Pure policy model for fake transport tests. A real transport must supply
// broker-session readiness, not only an IP/link bit. No modem is driven here.
class NetworkManager {
 public:
  NetworkAction tick(uint32_t nowMs, bool wifiBroker, bool lteBroker, bool lteAvailable);
  NetworkState state() const { return state_; }
 private:
  NetworkState state_ = NetworkState::DISCONNECTED;
  uint32_t since_ = 0;
};
