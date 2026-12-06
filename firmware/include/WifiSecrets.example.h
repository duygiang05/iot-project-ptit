#pragma once
// COPY this file to WifiSecrets.h (do NOT commit WifiSecrets.h).
// ESP32 and the laptop hosting Mosquitto must be on the same 2.4 GHz Wi-Fi/LAN.
#define WIFI_SSID "YOUR_2_4_GHZ_WIFI_NAME"
#define WIFI_PASSWORD "YOUR_WIFI_PASSWORD"
#define MQTT_HOST "192.168.1.100"  // Replace with your WINDOWS LAPTOP LAN IPv4 address.
#define MQTT_PORT 1884
#define MQTT_USERNAME "cane-connect-01"  // REAL broker account; keep the actual file private.
#define MQTT_PASSWORD "REPLACE_WITH_PRIVATE_PASSWORD"
