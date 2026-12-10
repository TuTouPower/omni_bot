// Native USB CDC control-channel state for the dual-mode HID bridge.
//
// The sketch feeds bytes read from the TinyUSB CDC port here, then dispatches
// the assembled line through the same `GattControlSession` state machine used
// by BLE GATT, so `hello` authentication, the 512-byte line limit, request-ID
// parsing and `in_mode` path guards are identical on both transports.
//
// The cable is the trust boundary: a native USB link is physically authorized,
// so the empty-token factory build accepts a bare `hello` exactly like an
// SMP-encrypted NVS-owner BLE link. The session has no idle timeout; it stays
// authenticated until the host unplugs or the bus suspends.
#pragma once

#include <cstddef>
#include <string>
#include <utility>

#include "control_session.h"
#include "protocol.h"

namespace obot {

class UsbCdcControl {
 public:
  explicit UsbCdcControl(std::string token = std::string())
      : token_(std::move(token)), session_(token_, 0, true) {}

  // A new physical attachment must start from a clean authentication epoch:
  // bytes left over from the previous host must never authenticate the next.
  void attach() {
    resetSession();
    attached_ = true;
  }

  void detach() {
    attached_ = false;
    resetSession();
    session_.onDisconnect();
    session_.consumeRelease();
  }

  bool attached() const { return attached_; }

  bool authenticated() const { return attached_ && session_.authenticated(); }

  GattControlSession &session() { return session_; }

  // Accumulates one byte. Returns true once a complete line (or an oversized
  // line that hit the 512-byte cap) is ready to be taken.
  bool feed(char ch) {
    const LineAccumulator::Status status = buffer_.feed(ch);
    if (status == LineAccumulator::Status::kPending) return false;
    overflowed_ = status == LineAccumulator::Status::kOverflow;
    return true;
  }

  std::string takeLine() {
    std::string line = buffer_.line();
    buffer_.reset();
    return line;
  }

  bool overflowed() const { return overflowed_; }

  const std::string &token() const { return token_; }

 private:
  void resetSession() {
    session_ = GattControlSession(token_, 0, true);
    buffer_.reset();
    overflowed_ = false;
  }

  std::string token_;
  GattControlSession session_;
  LineAccumulator buffer_;
  bool attached_ = false;
  bool overflowed_ = false;
};

// Control transport reported by `status.transport`.
enum class ControlTransport { kNone, kUsbCdc, kBleGatt };

inline const char *controlTransportName(ControlTransport transport) {
  switch (transport) {
    case ControlTransport::kUsbCdc:
      return "usb_cdc";
    case ControlTransport::kBleGatt:
      return "ble_gatt";
    case ControlTransport::kNone:
      break;
  }
  return "none";
}

}  // namespace obot
