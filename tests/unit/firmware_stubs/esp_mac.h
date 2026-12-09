#pragma once

#include <cstdint>

using esp_err_t = int;

enum esp_mac_type_t {
  ESP_MAC_WIFI_STA = 0,
  ESP_MAC_WIFI_SOFTAP = 1,
  ESP_MAC_BT = 2,
  ESP_MAC_ETH = 3,
};

inline int esp_read_mac(uint8_t *mac, esp_mac_type_t) {
  static constexpr uint8_t kStubMac[6] = {0x24, 0x6F, 0x28, 0xA1, 0xB2, 0xC3};
  for (int i = 0; i < 6; ++i) mac[i] = kStubMac[i];
  return 0;
}
