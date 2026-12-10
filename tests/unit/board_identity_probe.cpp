// Host-side probe for board_identity.h (BLE name / advertising backoff).
#include <cstdint>
#include <cstdio>
#include <iostream>
#include <string>

#include "board_identity.h"

int main(int argc, char **argv) {
  if (argc < 2) return 2;
  const std::string mode = argv[1];
  if (mode == "name" && argc == 3) {
    std::cout << aiou::deriveBleName(argv[2]);
    return 0;
  }
  if (mode == "backoff" && argc == 3) {
    std::cout << aiou::deriveAdvBackoffMs(argv[2]);
    return 0;
  }
  if (mode == "name_bytes" && argc == 8) {
    uint8_t mac[6] = {};
    for (int i = 0; i < 6; ++i) mac[i] = static_cast<uint8_t>(std::stoul(argv[2 + i]));
    std::cout << aiou::deriveBleName(mac);
    return 0;
  }
  if (mode == "backoff_bytes" && argc == 8) {
    uint8_t mac[6] = {};
    for (int i = 0; i < 6; ++i) mac[i] = static_cast<uint8_t>(std::stoul(argv[2 + i]));
    std::cout << aiou::deriveAdvBackoffMs(mac);
    return 0;
  }
  if (mode == "fallback") {
    std::cout << aiou::deriveBleName(static_cast<const uint8_t *>(nullptr)) << " "
              << aiou::deriveAdvBackoffMs(static_cast<const uint8_t *>(nullptr));
    return 0;
  }
  std::fprintf(stderr, "bad args\n");
  return 2;
}
