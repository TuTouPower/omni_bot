// Lightweight I2S microphone presence detector.
//
// A real INMP441 always produces a small amount of acoustic dither. An unpopulated
// SD input or a floating pin reads as all 0 / all 0xFFFF / a constant DC level.
// The detector classifies consecutive 10 ms frames and confirms a transition so a
// single glitch cannot flip the reported capability. It is deliberately free of
// Arduino/ESP-IDF dependencies so the host tests compile the same code.
#pragma once

#include <atomic>
#include <cstddef>
#include <cstdint>

namespace aiou {

enum class MicState {
  kUnknown,
  kReady,
  kAbsent,
};

inline const char *micStateName(MicState state) {
  switch (state) {
    case MicState::kReady:
      return "ready";
    case MicState::kAbsent:
      return "absent";
    default:
      return "unknown";
  }
}

class MicSignalMonitor {
 public:
  // Peak-to-peak and zero-crossing floors separate acoustic dither from a flat
  // constant level. 24 LSB is ~0.07% of full scale, well below normal mic noise.
  static constexpr int kLivePeakToPeak = 24;
  static constexpr int kLiveZeroCrossings = 2;
  static constexpr uint32_t kReadyConfirmFrames = 4;
  static constexpr uint32_t kAbsentConfirmFrames = 10;

  void feed(const int16_t *samples, size_t count) {
    if (!samples || count < 2) return;
    int16_t low = samples[0];
    int16_t high = samples[0];
    int crossings = 0;
    int previousSign = 0;
    for (size_t i = 0; i < count; ++i) {
      const int16_t value = samples[i];
      if (value < low) low = value;
      if (value > high) high = value;
      const int sign = value > 0 ? 1 : (value < 0 ? -1 : 0);
      if (sign != 0) {
        if (previousSign != 0 && sign != previousSign) ++crossings;
        previousSign = sign;
      }
    }
    const int peakToPeak = static_cast<int>(high) - static_cast<int>(low);
    // Extra guard for a constant int16 minimum/maximum stream that would otherwise
    // overflow the subtraction above.
    const bool flat = (high == low) || peakToPeak < kLivePeakToPeak;
    const bool live = !flat && crossings >= kLiveZeroCrossings;
    if (live) {
      ++liveFrames_;
      deadFrames_ = 0;
      if (state() != MicState::kReady && liveFrames_ >= kReadyConfirmFrames) {
        state_.store(MicState::kReady, std::memory_order_relaxed);
      }
    } else {
      ++deadFrames_;
      liveFrames_ = 0;
      if (state() != MicState::kAbsent && deadFrames_ >= kAbsentConfirmFrames) {
        state_.store(MicState::kAbsent, std::memory_order_relaxed);
      }
    }
  }

  MicState state() const { return state_.load(std::memory_order_relaxed); }

  bool ready() const { return state() == MicState::kReady; }

  bool absent() const { return state() == MicState::kAbsent; }

  void reset() {
    state_.store(MicState::kUnknown, std::memory_order_relaxed);
    liveFrames_ = 0;
    deadFrames_ = 0;
  }

 private:
  std::atomic<MicState> state_{MicState::kUnknown};
  uint32_t liveFrames_ = 0;
  uint32_t deadFrames_ = 0;
};

}  // namespace aiou
