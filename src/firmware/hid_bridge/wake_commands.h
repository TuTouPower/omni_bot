// Wake catalog / wake switch replies shared by every control channel.
//
// The catalog is a property of the voice service, so it must not depend on the
// transport that asks: BLE GATT, USB CDC and Wi-Fi TCP all report the same
// catalog, and a board without a usable voice service reports the same
// `err voice unavailable` instead of falling through to the pointer command
// table (`err unknown command`). Kept free of Arduino/ESP-IDF dependencies so
// the host probe compiles it directly.
#pragma once

#include <string>

#include "wake_selection.h"

namespace obot::audio {

// wake_list answer. `selection` is null whenever the voice service is compiled
// out or has not finished loading models, which is exactly the unavailability
// contract the phone surfaces as `wake_catalog_error`.
inline std::string wakeCatalogReply(const WakeSelection *selection) {
  return selection ? "ok " + selection->list() : std::string("err voice unavailable");
}

// wake_set validation. Returns an empty string and stores the model index when
// the audio task must perform the switch; otherwise the caller replies with the
// error verbatim. The order is contractual: an unusable catalog outranks an
// unknown word, and an unknown word outranks an already pending switch.
inline std::string planWakeSwitch(const WakeSelection *selection, const std::string &word,
                                  bool pending, int *index) {
  if (!selection) return "err voice unavailable";
  const int found = wakeIndex(word);
  if (!selection->available(found)) return "err unknown wake word";
  if (pending) return "err wake switch busy";
  if (index) *index = found;
  return std::string();
}

}  // namespace obot::audio
