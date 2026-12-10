// Per-board BLE identity derived from the chip Bluetooth MAC.
//
// Pure C++ so host tests exercise the exact derivation the sketch wires into
// BLE advertising. MAC byte order is MSB-first as displayed in the standard
// "AA:BB:CC:DD:EE:FF" text form (esp_read_mac / BTAddress::toString order).
#pragma once

#include <cstddef>
#include <cstdint>
#include <string>

namespace obot {

inline constexpr const char *kBleNamePrefix = "AI Fei-";
inline constexpr uint32_t kAdvBackoffMaxMs = 600;

// Parse "AA:BB:CC:DD:EE:FF" (colon or hyphen separated) or 12 hex digits,
// case-insensitive. Returns false and leaves `mac` untouched on any input
// that is not exactly 6 well-formed hex bytes.
inline bool parseMac(const std::string &text, uint8_t mac[6]) {
  auto nibble = [](char c, uint8_t *out) {
    if (c >= '0' && c <= '9') {
      *out = static_cast<uint8_t>(c - '0');
      return true;
    }
    if (c >= 'a' && c <= 'f') {
      *out = static_cast<uint8_t>(c - 'a' + 10);
      return true;
    }
    if (c >= 'A' && c <= 'F') {
      *out = static_cast<uint8_t>(c - 'A' + 10);
      return true;
    }
    return false;
  };
  uint8_t parsed[6] = {};
  std::size_t digits = 0;
  for (char c : text) {
    if (c == ':' || c == '-') continue;
    uint8_t value = 0;
    if (!nibble(c, &value) || digits >= 12) return false;
    parsed[digits / 2] = static_cast<uint8_t>((parsed[digits / 2] << 4) | value);
    ++digits;
  }
  if (digits != 12) return false;
  for (std::size_t i = 0; i < 6; ++i) mac[i] = parsed[i];
  return true;
}

inline bool macIsZero(const uint8_t mac[6]) {
  return mac == nullptr || (mac[0] | mac[1] | mac[2] | mac[3] | mac[4] | mac[5]) == 0;
}

// "AI Fei-" + last 3 MAC bytes as 6 uppercase hex digits. A null or all-zero
// MAC deterministically falls back to the "AI Fei-000000" name.
inline std::string deriveBleName(const uint8_t mac[6]) {
  static constexpr char kHex[] = "0123456789ABCDEF";
  std::string name = kBleNamePrefix;
  if (macIsZero(mac)) {
    name += "000000";
    return name;
  }
  for (std::size_t i = 3; i < 6; ++i) {
    name += kHex[mac[i] >> 4];
    name += kHex[mac[i] & 0x0F];
  }
  return name;
}

inline std::string deriveBleName(const std::string &macText) {
  uint8_t mac[6] = {};
  if (!parseMac(macText, mac)) return deriveBleName(static_cast<const uint8_t *>(nullptr));
  return deriveBleName(mac);
}

// Deterministic FNV-1a hash of all 6 MAC bytes mapped into 0..600 ms. Same
// MAC always yields the same backoff; a null MAC hashes as all-zero.
inline uint32_t deriveAdvBackoffMs(const uint8_t mac[6]) {
  uint32_t hash = 2166136261u;
  for (std::size_t i = 0; i < 6; ++i) {
    hash ^= mac == nullptr ? 0 : mac[i];
    hash *= 16777619u;
  }
  return hash % (kAdvBackoffMaxMs + 1);
}

inline uint32_t deriveAdvBackoffMs(const std::string &macText) {
  uint8_t mac[6] = {};
  if (!parseMac(macText, mac)) return deriveAdvBackoffMs(static_cast<const uint8_t *>(nullptr));
  return deriveAdvBackoffMs(mac);
}

}  // namespace obot
