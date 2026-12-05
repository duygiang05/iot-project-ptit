#include "NetworkManager.h"
#include <assert.h>
#include <iostream>

int main() {
  NetworkManager network;
  assert(network.tick(0, false, false, true) == NetworkAction::TRY_WIFI);
  assert(network.tick(5000, false, false, true) == NetworkAction::NONE);
  assert(network.tick(10000, false, false, true) == NetworkAction::TRY_LTE);
  assert(network.state() == NetworkState::LTE_CONNECTING);
  assert(network.tick(10001, false, true, true) == NetworkAction::NONE);
  assert(network.state() == NetworkState::LTE_ONLINE);
  assert(network.tick(40002, false, true, true) == NetworkAction::TRY_WIFI);
  assert(network.tick(40003, true, true, true) == NetworkAction::NONE);
  assert(network.state() == NetworkState::WIFI_ONLINE);
  assert(network.tick(40004, false, false, true) == NetworkAction::TRY_WIFI);
  assert(network.state() == NetworkState::WIFI_CONNECTING);
  NetworkManager noLte;
  noLte.tick(0, false, false, false);
  noLte.tick(10000, false, false, false);
  assert(noLte.state() == NetworkState::BACKOFF);
  assert(noLte.tick(15000, false, false, false) == NetworkAction::TRY_WIFI);
  std::cout << "NetworkManager: broker readiness, fake LTE fallback, cooldown PASS\n";
}
