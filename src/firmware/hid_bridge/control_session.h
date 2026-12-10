// BLE GATT control-session state machine.
//
// Pure C++ so the host-side tests exercise the exact auth/validation/release logic
// the sketch wires to the GATT write characteristic. One GATT write is one command
// frame, using the same `<id> <command>` grammar as the Wi-Fi TCP channel.
#pragma once

#include <cstddef>
#include <cstdint>
#include <string>
#include <utility>

#include "protocol.h"

namespace obot {

constexpr std::size_t kGattMaxFrameBytes = kMaxLineBytes;
constexpr uint32_t kGattSessionTimeoutMs = 10000;

struct GattFrameResult {
  enum class Kind { kNone, kHello, kAuthFail, kCommand, kRejected, kTimedOut };
  Kind kind = Kind::kNone;
  bool releaseRequired = false;
  std::string reply;
  std::string request_id;
  Command command;
};

class GattControlSession {
 public:
  // `link_authorized` marks the current frame's transport as an
  // SMP-encrypted link already bound to the NVS owner. The GATT layer only
  // queues frames whose ownerLink() is valid and the sketch re-checks that
  // link before feeding, so this is defense-in-depth input, never a
  // substitute for the transport gate. It only matters for empty-token
  // builds (see feed()).
  explicit GattControlSession(std::string token, uint32_t timeout_ms = kGattSessionTimeoutMs,
                              bool link_authorized = false)
      : token_(std::move(token)), timeout_ms_(timeout_ms), link_authorized_(link_authorized) {}

  void setLinkAuthorized(bool authorized) { link_authorized_ = authorized; }
  bool linkAuthorized() const { return link_authorized_; }

  GattFrameResult feed(const std::string &frame, uint32_t now_ms) {
    GattFrameResult out;
    // Capture a numeric request id up front so every rejection that answers a
    // numbered request can be tagged with it: the USB CDC client routes replies
    // by id, so an untagged `err auth` / syntax rejection would strand its
    // waiter until the reply timeout.
    std::string prefix_id;
    std::string prefix_rest;
    const bool has_request_id = splitRequest(frame, &prefix_id, &prefix_rest);
    if (frame.size() > kGattMaxFrameBytes) {
      out.kind = GattFrameResult::Kind::kRejected;
      out.reply = "err line too long";
      if (has_request_id) out.request_id = prefix_id;
      return out;
    }

    // Any re-auth ends the current controller's session and forces a release.
    // Non-empty token builds keep the strict `hello <token>` check. Empty
    // token builds (factory generic image) accept a bare `hello` only on an
    // already-authorized encrypted owner link; the transport gate in the
    // GATT layer is what normally guarantees that precondition.
    if (frame.rfind("hello", 0) == 0) {
      if (authenticated_) out.releaseRequired = true;
      const bool ok = token_.empty() ? (link_authorized_ && frame == "hello")
                                     : frame == "hello " + token_;
      authenticated_ = ok;
      last_activity_ = now_ms;
      ++epoch_;
      out.kind = ok ? GattFrameResult::Kind::kHello : GattFrameResult::Kind::kAuthFail;
      out.reply = ok ? "ok hello" : "err auth";
      return out;
    }

    // Unauthenticated input is rejected without producing a Command, so no HID
    // report can be emitted for it.
    if (!authenticated_) {
      out.kind = GattFrameResult::Kind::kRejected;
      out.reply = "err auth";
      if (has_request_id) out.request_id = prefix_id;
      return out;
    }

    if (timedOut(now_ms)) {
      authenticated_ = false;
      out.releaseRequired = true;
      out.kind = GattFrameResult::Kind::kTimedOut;
      out.reply = "err auth";
      if (has_request_id) out.request_id = prefix_id;
      return out;
    }

    std::string id;
    std::string rest;
    if (!splitRequest(frame, &id, &rest)) {
      out.kind = GattFrameResult::Kind::kRejected;
      out.reply = "err missing request id";
      return out;
    }
    const Parsed parsed = parseGuardedCommand(rest);
    if (!parsed.ok) {
      out.kind = GattFrameResult::Kind::kRejected;
      out.reply = "err " + parsed.error;
      out.request_id = id;
      return out;
    }
    last_activity_ = now_ms;
    out.kind = GattFrameResult::Kind::kCommand;
    out.request_id = id;
    out.command = parsed.command;
    return out;
  }

  bool timedOut(uint32_t now_ms) const {
    return authenticated_ && timeout_ms_ != 0 && now_ms - last_activity_ > timeout_ms_;
  }

  void onDisconnect() {
    link_authorized_ = false;
    if (!authenticated_) return;
    authenticated_ = false;
    releasePending_ = true;
    ++epoch_;
  }

  bool consumeRelease() {
    const bool pending = releasePending_;
    releasePending_ = false;
    return pending;
  }

  bool authenticated() const { return authenticated_; }
  void touch(uint32_t now_ms) {
    if (authenticated_) last_activity_ = now_ms;
  }
  uint32_t epoch() const { return epoch_; }
  uint32_t lastActivityMs() const { return last_activity_; }

 private:
  std::string token_;
  uint32_t timeout_ms_;
  uint32_t last_activity_ = 0;
  uint32_t epoch_ = 0;
  bool authenticated_ = false;
  bool releasePending_ = false;
  bool link_authorized_ = false;
};

}  // namespace obot
