#include "NetworkManager.h"

NetworkAction NetworkManager::tick(uint32_t nowMs, bool wifiBroker, bool lteBroker,
                                   bool lteAvailable) {
  switch (state_) {
    case NetworkState::DISCONNECTED:
      state_ = NetworkState::WIFI_CONNECTING; since_ = nowMs;
      return NetworkAction::TRY_WIFI;
    case NetworkState::WIFI_CONNECTING:
      if (wifiBroker) { state_ = NetworkState::WIFI_ONLINE; since_ = nowMs; }
      else if (nowMs - since_ >= 10000) {
        state_ = lteAvailable ? NetworkState::LTE_CONNECTING : NetworkState::BACKOFF;
        since_ = nowMs;
        return lteAvailable ? NetworkAction::TRY_LTE : NetworkAction::NONE;
      }
      return NetworkAction::NONE;
    case NetworkState::WIFI_ONLINE:
      if (!wifiBroker) { state_ = NetworkState::WIFI_CONNECTING; since_ = nowMs;
                         return NetworkAction::TRY_WIFI; }
      return NetworkAction::NONE;
    case NetworkState::LTE_CONNECTING:
      if (wifiBroker) { state_ = NetworkState::WIFI_ONLINE; since_ = nowMs; }
      else if (lteBroker) { state_ = NetworkState::LTE_ONLINE; since_ = nowMs; }
      else if (nowMs - since_ >= 10000) { state_ = NetworkState::BACKOFF; since_ = nowMs; }
      return NetworkAction::NONE;
    case NetworkState::LTE_ONLINE:
      if (wifiBroker) { state_ = NetworkState::WIFI_ONLINE; since_ = nowMs; }
      else if (!lteBroker) { state_ = NetworkState::BACKOFF; since_ = nowMs; }
      else if (nowMs - since_ >= 30000) {
        state_ = NetworkState::WIFI_CONNECTING; since_ = nowMs;
        return NetworkAction::TRY_WIFI;
      }
      return NetworkAction::NONE;
    case NetworkState::BACKOFF:
      if (wifiBroker) { state_ = NetworkState::WIFI_ONLINE; since_ = nowMs; }
      else if (nowMs - since_ >= 5000) {
        state_ = NetworkState::WIFI_CONNECTING; since_ = nowMs;
        return NetworkAction::TRY_WIFI;
      }
      return NetworkAction::NONE;
  }
  return NetworkAction::NONE;
}
