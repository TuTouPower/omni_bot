// Host probe for the pure audio logic in audio.h.
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <iostream>
#include <sstream>
#include <string>
#include <vector>

#include "audio.h"
#include "mic_probe.h"

namespace {

std::string toHex(const uint8_t *data, size_t count) {
  static const char digits[] = "0123456789abcdef";
  std::string out;
  for (size_t i = 0; i < count; i++) {
    out.push_back(digits[data[i] >> 4]);
    out.push_back(digits[data[i] & 0x0f]);
  }
  return out;
}

std::vector<int16_t> makeSpeech() {
  std::vector<int16_t> pcm(obot::audio::kAdpcmBlockSamples);
  for (size_t i = 0; i < pcm.size(); i++) {
    const double t = static_cast<double>(i) / obot::audio::kSampleRateHz;
    const double envelope = 0.3 + 0.5 * std::abs(std::sin(3.14159 * t * 3));
    pcm[i] = static_cast<int16_t>(12000 * envelope * std::sin(2 * 3.14159 * 220 * t));
  }
  return pcm;
}

int adpcmRoundTrip() {
  const std::vector<int16_t> pcm = makeSpeech();
  std::vector<uint8_t> compressed(4096);
  obot::audio::AdpcmEncoder encoder;
  const size_t encoded = encoder.encode(pcm.data(), pcm.size(), compressed.data(), compressed.size());
  std::vector<int16_t> decoded(4096);
  obot::audio::AdpcmDecoder decoder;
  const size_t decodedCount = decoder.decode(compressed.data(), encoded, decoded.data(), decoded.size());
  long maxError = 0;
  for (size_t i = 0; i < decodedCount && i < pcm.size(); i++) {
    maxError = std::max(maxError, std::labs(static_cast<long>(pcm[i]) - decoded[i]));
  }
  std::printf("samples=%zu encoded=%zu decoded=%zu ratio=%.2f max_error=%ld\n", pcm.size(), encoded,
              decodedCount, static_cast<double>(pcm.size() * 2) / encoded, maxError);
  return 0;
}

int adpcmTruncate() {
  const std::vector<int16_t> pcm = makeSpeech();
  std::vector<uint8_t> compressed(20);
  obot::audio::AdpcmEncoder encoder;
  const size_t encoded = encoder.encode(pcm.data(), pcm.size(), compressed.data(), compressed.size());
  std::vector<int16_t> decoded(4096);
  obot::audio::AdpcmDecoder decoder;
  const size_t decodedCount = decoder.decode(compressed.data(), encoded, decoded.data(), decoded.size());
  std::printf("encoded=%zu decoded=%zu hex=%s\n", encoded, decodedCount,
              toHex(compressed.data(), encoded).c_str());
  return 0;
}

int ringScenario() {
  obot::audio::PcmRing<8> ring;
  int16_t batch[12];
  for (int i = 0; i < 12; i++) batch[i] = static_cast<int16_t>(100 + i);
  const size_t dropped = ring.push(batch, 12);
  int16_t out[16] = {};
  const size_t popped = ring.pop(out, 16);
  std::string values;
  for (size_t i = 0; i < popped; i++) values += std::to_string(out[i]) + ",";
  std::printf("dropped=%zu size=%zu popped=%zu values=%s\n", dropped, ring.size(), popped,
              values.c_str());
  return 0;
}

const char *eventName(obot::audio::VadEvent event) {
  switch (event) {
    case obot::audio::VadEvent::kSpeechStart:
      return "start";
    case obot::audio::VadEvent::kSilenceEnd:
      return "silence_end";
    case obot::audio::VadEvent::kMaxDurationEnd:
      return "max_end";
    default:
      return "none";
  }
}

int vadScenario() {
  obot::audio::Vad vad(200, 300, 2000);
  std::string line;
  uint32_t now = 0;
  while (std::getline(std::cin, line)) {
    std::istringstream stream(line);
    std::string command;
    stream >> command;
    obot::audio::VadEvent event = obot::audio::VadEvent::kNone;
    if (command == "feed") {
      unsigned rms = 0;
      stream >> rms >> now;
      event = vad.feed(static_cast<uint16_t>(rms), now);
    } else if (command == "trigger") {
      stream >> now;
      event = vad.trigger(now);
    } else if (command == "mute") {
      stream >> now;
      vad.setMuted(true, now);
    } else if (command == "unmute") {
      stream >> now;
      vad.setMuted(false, now);
    }
    std::printf("event=%s recording=%d muted=%d\n", eventName(event), vad.recording() ? 1 : 0,
                vad.muted(now) ? 1 : 0);
  }
  return 0;
}

int framerScenario() {
  obot::audio::AudioFramer framer;
  std::vector<uint8_t> out(32);
  const uint8_t payload[4] = {0xde, 0xad, 0xbe, 0xef};
  const size_t start = framer.build(out.data(), out.size(), obot::audio::AudioFlags::kStart, nullptr, 0);
  const std::string startHex = toHex(out.data(), start);
  const size_t data = framer.build(out.data(), 10, obot::audio::AudioFlags::kData, payload, 4);
  const std::string dataHex = toHex(out.data(), data);
  const size_t end = framer.build(out.data(), out.size(), obot::audio::AudioFlags::kEnd, nullptr, 0);
  const std::string endHex = toHex(out.data(), end);
  std::printf("start=%zu:%s data=%zu:%s end=%zu:%s seq=%u\n", start, startHex.c_str(), data,
              dataHex.c_str(), end, endHex.c_str(), framer.sequence());
  return 0;
}

int abortScenario() {
  obot::audio::PcmRing<8> ring;
  int16_t batch[4] = {1, 2, 3, 4};
  ring.push(batch, 4);
  obot::audio::Vad vad(200, 300, 2000);
  vad.trigger(10);
  obot::audio::AudioFramer framer;
  uint8_t frame[obot::audio::AudioFramer::kHeaderBytes];
  framer.build(frame, sizeof(frame), obot::audio::AudioFlags::kData, nullptr, 0);
  bool recording = true;
  obot::audio::abortAudioSession(ring, vad, framer, recording);
  std::printf("recording=%d ring=%zu vad=%d seq=%u\n", recording ? 1 : 0, ring.size(),
              vad.recording() ? 1 : 0, framer.sequence());
  return 0;
}

int framerNullScenario() {
  obot::audio::AudioFramer framer;
  uint8_t out[16];
  const size_t bytes = framer.build(out, sizeof(out), obot::audio::AudioFlags::kData, nullptr, 4);
  std::printf("bytes=%zu hex=%s\n", bytes, toHex(out, bytes).c_str());
  return 0;
}

std::vector<int16_t> liveFrame() {
  std::vector<int16_t> pcm(obot::audio::kSamplesPerFrame);
  for (size_t i = 0; i < pcm.size(); i++) {
    const double t = static_cast<double>(i) / obot::audio::kSampleRateHz;
    pcm[i] = static_cast<int16_t>(300 * std::sin(2 * 3.14159 * 220 * t));
  }
  return pcm;
}

void feedFlat(obot::MicSignalMonitor &monitor, int16_t value, int frames) {
  std::vector<int16_t> pcm(obot::audio::kSamplesPerFrame, value);
  for (int i = 0; i < frames; i++) monitor.feed(pcm.data(), pcm.size());
}

void feedLive(obot::MicSignalMonitor &monitor, int frames) {
  const std::vector<int16_t> pcm = liveFrame();
  for (int i = 0; i < frames; i++) monitor.feed(pcm.data(), pcm.size());
}

const char *micStateText(obot::MicState state) { return obot::micStateName(state); }

int micScenario(const std::string &name) {
  obot::MicSignalMonitor monitor;
  if (name == "floating_zero") {
    feedFlat(monitor, 0, 12);
  } else if (name == "constant_dc") {
    feedFlat(monitor, 1200, 12);
  } else if (name == "constant_max") {
    feedFlat(monitor, 32767, 12);
  } else if (name == "constant_min") {
    feedFlat(monitor, -32768, 12);
  } else if (name == "live_speech") {
    feedLive(monitor, 4);
  } else if (name == "hot_recovery") {
    feedFlat(monitor, 0, 12);
    std::printf("before=%s ", micStateText(monitor.state()));
    feedLive(monitor, 4);
  } else if (name == "short_glitch_keeps_ready") {
    feedLive(monitor, 4);
    feedFlat(monitor, 1200, 3);
  } else if (name == "unknown_until_confirmed") {
    feedLive(monitor, 3);
  } else {
    return 3;
  }
  std::printf("state=%s\n", micStateText(monitor.state()));
  return 0;
}

int limitsScenario() {
  std::printf(
      "rate=%u channels=%u bits=%u frame=%zu block=%zu pins=%d,%d,%d,%d boot=%d reserved=%d\n",
      obot::audio::kSampleRateHz, obot::audio::kChannels, obot::audio::kBitsPerSample,
      obot::audio::kSamplesPerFrame, obot::audio::kAdpcmBlockSamples,
      obot::audio::kPinI2sSck, obot::audio::kPinI2sWs, obot::audio::kPinI2sSd,
      obot::audio::kPinPtt, obot::audio::kPinBoot,
      obot::audio::isReservedPin(obot::audio::kPinI2sSck) ? 1 : 0);
  return 0;
}

}  // namespace

int main(int argc, char **argv) {
  if (argc < 2) return 2;
  const std::string mode = argv[1];
  if (mode == "limits") return limitsScenario();
  if (mode == "adpcm_roundtrip") return adpcmRoundTrip();
  if (mode == "adpcm_truncate") return adpcmTruncate();
  if (mode == "ring") return ringScenario();
  if (mode == "vad") return vadScenario();
  if (mode == "framer") return framerScenario();
  if (mode == "abort") return abortScenario();
  if (mode == "framer_null") return framerNullScenario();
  if (mode == "mic") {
    if (argc < 3) return 2;
    return micScenario(argv[2]);
  }
  std::fprintf(stderr, "unknown mode\n");
  return 2;
}
