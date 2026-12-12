#pragma once

#include <BLE.h>
#include <Preferences.h>
#include <atomic>
#include <esp_mac.h>
#include <functional>
#include <mutex>
#include <string>
#include <tusb.h>

#include "board_identity.h"
#include "pairing_window.h"

class BleHid {
public:
  enum Report : uint8_t { Mouse = 2, Consumer = 3, Touch = 4, TouchMax = 5 };

  // MT Protocol B two-slot report (mirrors the USB AbsMouse layout): slot 0,
  // slot 1, then Contact Count = active contacts (0..2).
  struct __attribute__((packed)) TouchReport {
    uint8_t flags;         // slot 0 bit0 = Tip Switch
    uint8_t contactId;     // slot 0 identifier (0)
    uint16_t x;            // slot 0 0..32767 absolute X
    uint16_t y;            // slot 0 0..32767 absolute Y
    uint8_t flags2;        // slot 1 bit0 = Tip Switch
    uint8_t contactId2;    // slot 1 identifier (1)
    uint16_t x2;           // slot 1 X
    uint16_t y2;           // slot 1 Y
    uint8_t contactCount;  // active contacts in this frame (0..2)
  };

  /** 已派生的板广播名（板号单源：status 回报与广播同源复用）。 */
  const std::string &deviceName() const { return deviceName_; }

  bool begin(const std::function<void(BLEServer)> &configureServer = {}) {
    // Unique per-board name + deterministic advertising backoff from the BT
    // MAC (readable before BLE init). esp_read_mac failure leaves zeros,
    // which derive to the deterministic fallback identity.
    uint8_t mac[6] = {};
    static_cast<void>(esp_read_mac(mac, ESP_MAC_BT));
    deviceName_ = obot::deriveBleName(mac);
    advBackoffMs_ = obot::deriveAdvBackoffMs(mac);
    if (!preferences_.begin("ble_hid", false) || !BLE.begin(deviceName_.c_str())) return false;
    // Near-field tier: boards sit centimetres apart in a row, full power
    // saturates neighbouring receivers. 0 dBm is a supported quantized level.
    BLE.setPower(0);
    {
      std::lock_guard<std::mutex> lock(stateMux_);
      pairing_.begin(preferences_.getString("phone").c_str(), millis());
    }
    auto security = BLE.getSecurity();
    security.setIOCapability(BLEIOCapability::NoInputNoOutput);
    security.setAuthenticationMode(true, false, true);
    // On Bluedroid this rejects strangers early; on ESP32-S3 NimBLE (esp32:esp32@4.0.0)
    // securityRequestCb is not invoked, so onIdentity + pruneUnauthorizedBonds() enforce owner lock.
    security.onSecurityRequest([this](const BLEConnInfo &peer) {
      std::lock_guard<std::mutex> lock(stateMux_);
      return pairing_.allowsSecurityRequest(peer.getAddress().toString().c_str(),
                                            peer.getIdAddress().toString().c_str(), millis());
    });

    server_ = BLE.createServer();
    server_.onConnect([this](BLEServer server, const BLEConnInfo &peer) {
      bool allowed = false;
      {
        std::lock_guard<std::mutex> lock(stateMux_);
        allowed = pairing_.allowsConnection(millis());
      }
      if (!allowed || peer_.load(std::memory_order_acquire) != NO_PEER) {
        server.disconnect(peer.getHandle());
        return;
      }
      handshakeStarted_.store(millis(), std::memory_order_release);
      ++linkEpoch_;
      peer_.store(peer.getHandle(), std::memory_order_release);
      ++epoch_;
    });
    server_.onIdentity([this](BLEServer &server, const BLEConnInfo &peer) {
      if (peer.getHandle() != peer_.load() || !peer.isEncrypted()) return;
      const uint32_t now = millis();
      bool accepted = false;
      bool shouldPrune = false;
      {
        std::lock_guard<std::mutex> lock(stateMux_);
        pairing_.refresh(now);
        if (!pairing_.hasOwner()) {
          if (peer.isBonded() && pairing_.canClaimOwner(now)) {
            const String address(peer.getIdAddress().toString().c_str());
            if (!address.isEmpty() && preferences_.putString("phone", address) > 0) {
              accepted = pairing_.claimOwner(address.c_str(), now);
            }
          }
          shouldPrune = !accepted && peer.isBonded();
        } else {
          accepted = pairing_.matchesOwner(peer.getAddress().toString().c_str(),
                                           peer.getIdAddress().toString().c_str());
          shouldPrune = !accepted && peer.isBonded();
        }
      }
      if (shouldPrune) pruneBonds_.store(true);
      if (!accepted) {
        server.disconnect(peer.getHandle());
        return;
      }
      authorized_.store(peer.getHandle());
    });
    server_.onDisconnect([this](BLEServer, const BLEConnInfo &peer, uint8_t) {
      uint32_t leaving = peer.getHandle();
      if (peer_.compare_exchange_strong(leaving, NO_PEER)) {
        authorized_.store(NO_PEER);
        ++linkEpoch_;
        ++epoch_;
        bool shouldAdv = false;
        if (!unpairing_.load()) {
          std::lock_guard<std::mutex> lock(stateMux_);
          pairing_.refresh(millis());
          shouldAdv = pairing_.shouldAdvertise(millis());
        }
        if (shouldAdv) {
          // MAC-derived stagger so a row of boards never re-advertises in lockstep.
          advEarliestMs_ = millis() + advBackoffMs_;
          reAdvertisePending_.store(true);
        }
      }
    });

    static constexpr uint8_t reportMap[] = {
      // Relative pointer (5-byte hid_mouse_report_t: buttons, x, y, wheel, pan).
      // Wrapped in Consumer Control Application Collection with Mouse Physical
      // Collection so Linux hid-multitouch does not suppress the relative fallback
      // device while hid-input still registers BTN_MOUSE + REL_X/Y/WHEEL/HWHEEL.
      0x05, 0x0C,        // Usage Page (Consumer)
      0x09, 0x01,        // Usage (Consumer Control)
      0xA1, 0x01,        // Collection (Application)
      0x85, Mouse,       //   Report ID (Mouse)
      0x05, 0x01,        //   Usage Page (Generic Desktop)
      0x09, 0x02,        //   Usage (Mouse)
      0xA1, 0x00,        //   Collection (Physical)
      0x05, 0x09,        //     Usage Page (Button)
      0x19, 0x01,        //     Usage Minimum (Button 1)
      0x29, 0x05,        //     Usage Maximum (Button 5)
      0x15, 0x00,        //     Logical Minimum (0)
      0x25, 0x01,        //     Logical Maximum (1)
      0x95, 0x05,        //     Report Count (5)
      0x75, 0x01,        //     Report Size (1)
      0x81, 0x02,        //     Input (Data, Var, Abs)
      0x95, 0x01,        //     Report Count (1)
      0x75, 0x03,        //     Report Size (3)
      0x81, 0x03,        //     Input (Const, Var, Abs)
      0x05, 0x01,        //     Usage Page (Generic Desktop)
      0x09, 0x30,        //     Usage (X)
      0x09, 0x31,        //     Usage (Y)
      0x09, 0x38,        //     Usage (Wheel)
      0x15, 0x81,        //     Logical Minimum (-127)
      0x25, 0x7F,        //     Logical Maximum (127)
      0x75, 0x08,        //     Report Size (8)
      0x95, 0x03,        //     Report Count (3)
      0x81, 0x06,        //     Input (Data, Var, Rel)
      0x05, 0x0C,        //     Usage Page (Consumer)
      0x0A, 0x38, 0x02,  //     Usage (AC Pan)
      0x15, 0x81,        //     Logical Minimum (-127)
      0x25, 0x7F,        //     Logical Maximum (127)
      0x75, 0x08,        //     Report Size (8)
      0x95, 0x01,        //     Report Count (1)
      0x81, 0x06,        //     Input (Data, Var, Rel)
      0xC0,              //   End Collection (Physical)
      0xC0,              // End Collection (Application)
      TUD_HID_REPORT_DESC_CONSUMER(HID_REPORT_ID(Consumer)),
      // Multi-touch Digitizer Touch Screen (0..32767 absolute X/Y).
      // Contact Count Maximum = 2 ensures Linux exposes ABS_MT_SLOT 0..1 so
      // Android MultiTouchMotionAccumulator uses MT Protocol B and retains
      // unchanged axes across horizontal/vertical swipes (see docs/findings/d003).
      0x05, 0x0D,        // Usage Page (Digitizers)
      0x09, 0x04,        // Usage (Touch Screen)
      0xA1, 0x01,        // Collection (Application)
      0x85, Touch,       //   Report ID (Touch)
      0x09, 0x22,        //   Usage (Finger)
      0xA1, 0x02,        //   Collection (Logical)
      0x09, 0x42,        //     Usage (Tip Switch)
      0x15, 0x00,        //     Logical Minimum (0)
      0x25, 0x01,        //     Logical Maximum (1)
      0x75, 0x01,        //     Report Size (1)
      0x95, 0x01,        //     Report Count (1)
      0x81, 0x02,        //     Input (Data, Var, Abs)
      0x75, 0x07,        //     Report Size (7)
      0x95, 0x01,        //     Report Count (1)
      0x81, 0x03,        //     Input (Const, Var, Abs)
      0x09, 0x51,        //     Usage (Contact Identifier)
      0x15, 0x00,        //     Logical Minimum (0)
      0x26, 0xFF, 0x00,  //     Logical Maximum (255)
      0x75, 0x08,        //     Report Size (8)
      0x95, 0x01,        //     Report Count (1)
      0x81, 0x02,        //     Input (Data, Var, Abs)
      0x05, 0x01,        //     Usage Page (Generic Desktop)
      0x09, 0x30,        //     Usage (X)
      0x09, 0x31,        //     Usage (Y)
      0x15, 0x00,        //     Logical Minimum (0)
      0x26, 0xFF, 0x7F,  //     Logical Maximum (32767)
      0x35, 0x00,        //     Physical Minimum (0)
      0x46, 0xFF, 0x7F,  //     Physical Maximum (32767)
      0x75, 0x10,        //     Report Size (16)
      0x95, 0x02,        //     Report Count (2)
      0x81, 0x02,        //     Input (Data, Var, Abs)
      0xC0,              //   End Collection (Logical)
      0x05, 0x0D,        //   Usage Page (Digitizers) — reset after slot 0 X/Y Generic Desktop
      0x09, 0x22,        //   Usage (Finger) — slot 1 for pinch
      0xA1, 0x02,        //   Collection (Logical)
      0x09, 0x42,        //     Usage (Tip Switch)
      0x15, 0x00,        //     Logical Minimum (0)
      0x25, 0x01,        //     Logical Maximum (1)
      0x75, 0x01,        //     Report Size (1)
      0x95, 0x01,        //     Report Count (1)
      0x81, 0x02,        //     Input (Data, Var, Abs)
      0x75, 0x07,        //     Report Size (7)
      0x95, 0x01,        //     Report Count (1)
      0x81, 0x03,        //     Input (Const, Var, Abs)
      0x09, 0x51,        //     Usage (Contact Identifier)
      0x15, 0x00,        //     Logical Minimum (0)
      0x26, 0xFF, 0x00,  //     Logical Maximum (255)
      0x75, 0x08,        //     Report Size (8)
      0x95, 0x01,        //     Report Count (1)
      0x81, 0x02,        //     Input (Data, Var, Abs)
      0x05, 0x01,        //     Usage Page (Generic Desktop)
      0x09, 0x30,        //     Usage (X)
      0x09, 0x31,        //     Usage (Y)
      0x15, 0x00,        //     Logical Minimum (0)
      0x26, 0xFF, 0x7F,  //     Logical Maximum (32767)
      0x35, 0x00,        //     Physical Minimum (0)
      0x46, 0xFF, 0x7F,  //     Physical Maximum (32767)
      0x75, 0x10,        //     Report Size (16)
      0x95, 0x02,        //     Report Count (2)
      0x81, 0x02,        //     Input (Data, Var, Abs)
      0xC0,              //   End Collection (Logical)
      0x05, 0x0D,        //   Usage Page (Digitizers)
      0x09, 0x54,        //   Usage (Contact Count)
      0x15, 0x00,        //   Logical Minimum (0)
      0x25, 0x02,        //   Logical Maximum (2)
      0x75, 0x08,        //   Report Size (8)
      0x95, 0x01,        //   Report Count (1)
      0x81, 0x02,        //   Input (Data, Var, Abs)
      0x85, TouchMax,    //   Report ID (TouchMax)
      0x09, 0x55,        //   Usage (Contact Count Maximum)
      0x15, 0x01,        //   Logical Minimum (1)
      0x25, 0x02,        //   Logical Maximum (2)
      0x75, 0x08,        //   Report Size (8)
      0x95, 0x01,        //   Report Count (1)
      0xB1, 0x02,        //   Feature (Data, Var, Abs)
      0xC0,              // End Collection (Application)
    };
    BLEHIDDevice hid(server_);
    hid.manufacturer("AI Fei");
    hid.hidInfo(0, 0x02);
    hid.reportMap(reportMap, sizeof(reportMap));
    hid.setBatteryLevel(100);
    reports_[Mouse] = hid.inputReport(Mouse);
    reports_[Consumer] = hid.inputReport(Consumer);
    reports_[Touch] = hid.inputReport(Touch);
    auto touchMax = hid.featureReport(TouchMax);
    uint8_t maxContacts = 2;
    touchMax.setValue(&maxContacts, sizeof(maxContacts));
    initReport(Mouse, sizeof(hid_mouse_report_t));
    initReport(Consumer, sizeof(uint16_t));
    initReport(Touch, sizeof(TouchReport));
    // 额外服务必须在 server.start() 之前注册，才能出现在 GATT 表中。
    if (configureServer) configureServer(server_);
    server_.start();

    auto advertising = BLE.getAdvertising();
    advertising.setAppearance(BLE_APPEARANCE_HID_MOUSE);
    advertising.addServiceUUID(BLEUUID("1812"));
    // Full 13-char name in the scan response; the primary AD then carries
    // only flags+appearance+0x1812+TX power (14 B, incl. setTxPower below),
    // and even in the primary AD the name field would add 15 B (29 B total),
    // inside the 31 B legacy limit.
    advertising.setName(deviceName_.c_str());
    advertising.setTxPower(true);
    advertising.setScanResponse(true);
    // Drive restarts from service() outside GAP callbacks so NimBLE disconnect
    // cleanup cannot collide with inline or expired-window re-advertising.
    server_.advertiseOnDisconnect(false);
    // Power-on stagger: hold the first broadcast by this board's bounded
    // backoff so simultaneously powered boards do not collide on ch 37-39.
    if (advBackoffMs_ != 0) delay(static_cast<int>(advBackoffMs_));
    lastAdvAttemptMs_ = millis();
    advertisingWanted_ = static_cast<bool>(advertising.start());
    return advertisingWanted_;
  }

  // Wired control (native USB CDC) or a mounted USB HID path keeps the radio
  // silent: the cable already carries both control and input. The pairing
  // policy below still owns connection admission, so this only gates the
  // advertising radio, never `allowsConnection()` or the handshake watchdog.
  void setAdvertisingSuppressed(bool suppressed) {
    advertisingSuppressed_.store(suppressed, std::memory_order_release);
  }

  bool advertisingSuppressed() const {
    return advertisingSuppressed_.load(std::memory_order_acquire);
  }

  void service() {
    const uint32_t now = millis();
    bool wantAdv = false;
    {
      std::lock_guard<std::mutex> lock(stateMux_);
      pairing_.refresh(now);
      wantAdv = pairing_.shouldAdvertise(now);
    }
    const bool advAllowed = wantAdv && !advertisingSuppressed();
    if (pruneBonds_.exchange(false)) {
      pruneUnauthorizedBonds();
    }
    const uint32_t handle = peer_.load(std::memory_order_acquire);
    if (handle != NO_PEER && handle != authorized_.load(std::memory_order_acquire)) {
      const uint32_t started = handshakeStarted_.load(std::memory_order_acquire);
      const uint32_t handshakeNow = millis();
      if (!wantAdv || static_cast<int32_t>(handshakeNow - started) >= 10000) {
        handshakeStarted_.store(handshakeNow, std::memory_order_release);
        server_.disconnect(handle);
      }
    }
    const bool idle = peer_.load(std::memory_order_acquire) == NO_PEER;
    auto advertising = BLE.getAdvertising();
    if (!advAllowed) {
      reAdvertisePending_.store(false);
      if (advertisingWanted_ || advertising.isAdvertising()) {
        advertisingWanted_ = false;
        server_.advertiseOnDisconnect(false);
        advertising.stop();
      }
    } else if (idle && static_cast<int32_t>(now - advEarliestMs_) >= 0 &&
               (reAdvertisePending_.exchange(false) ||
                (!advertising.isAdvertising() &&
                 static_cast<uint32_t>(now - lastAdvAttemptMs_) >= 200))) {
      lastAdvAttemptMs_ = now;
      advertisingWanted_ = static_cast<bool>(advertising.start());
    }
  }

  bool clearStoredOwner() {
    std::lock_guard<std::mutex> lock(stateMux_);
    return preferences_.clear();
  }

  void finishUnpair() {
    unpairing_.store(true);
    reAdvertisePending_.store(false);
    authorized_.store(NO_PEER);
    armedEpoch_ = 0;
    ++linkEpoch_;
    ++epoch_;
    advertisingWanted_ = false;
    server_.advertiseOnDisconnect(false);
    const uint32_t handle = peer_.load(std::memory_order_acquire);
    if (handle != NO_PEER) {
      server_.disconnect(handle);
      peer_.store(NO_PEER, std::memory_order_release);
    }
    {
      std::lock_guard<std::mutex> lock(stateMux_);
      pairing_.reopenWindow(millis());
    }
    auto security = BLE.getSecurity();
    const auto bonded = security.getBondedDevices();
    for (const auto &addr : bonded) {
      security.deleteBond(addr);
    }
    if (!security.getBondedDevices().empty()) {
      security.deleteAllBonds();
    }
    unpairing_.store(false);
    if (advBackoffMs_ != 0) delay(static_cast<int>(advBackoffMs_));
    lastAdvAttemptMs_ = millis();
    advertisingWanted_ = static_cast<bool>(BLE.getAdvertising().start());
  }

  bool unpair() {
    if (!clearStoredOwner()) return false;
    finishUnpair();
    return true;
  }

  bool paired() const {
    std::lock_guard<std::mutex> lock(stateMux_);
    return pairing_.hasOwner();
  }

  bool pairingWindowOpen() const {
    std::lock_guard<std::mutex> lock(stateMux_);
    return pairing_.pairingWindowOpen(millis());
  }

  uint32_t pairingWindowRemainingSec() const {
    std::lock_guard<std::mutex> lock(stateMux_);
    return pairing_.pairingWindowRemainingSec(millis());
  }

  void disconnectOwner() {
    const uint32_t handle = peer_.load();
    if (handle != NO_PEER) {
      server_.disconnect(static_cast<uint16_t>(handle));
    }
  }

  bool ready() const {
    const uint32_t handle = peer_.load();
    return armedEpoch_ == epoch_.load() && linkReady(handle);
  }

  uint32_t ownerLink(const BLEConnInfo &peer) const {
    const uint32_t link = linkEpoch_.load();
    return authorized_.load() == peer.getHandle() && peer.isEncrypted() &&
                   link == linkEpoch_.load()
               ? link
               : 0;
  }

  uint32_t ownerLink(uint16_t *connection = nullptr) const {
    const uint32_t handle = authorized_.load();
    if (handle == NO_PEER) return 0;
    const uint32_t link = ownerLink(server_.getConnInfo(handle));
    if (link && connection) *connection = handle;
    return link;
  }

  bool isCurrentPeer(const BLEConnInfo &peer) const {
    return peer_.load() == peer.getHandle();
  }

  bool canRelease() const { return linkReady(peer_.load()); }

  bool touchSubscribed() const {
    const uint32_t handle = peer_.load();
    return encryptedOwner(handle) && reports_[Touch].isSubscribed(handle);
  }

  bool release() {
    armedEpoch_ = 0;
    const uint32_t epoch = epoch_.load();
    const uint32_t handle = peer_.load();
    if (!encryptedOwner(handle)) return false;
    const uint8_t neutral[kMaxReportBytes] = {};
    const bool mouseReleased = neutralize(Mouse, handle, neutral, sizeof(hid_mouse_report_t));
    const bool consumerReleased = neutralize(Consumer, handle, neutral, sizeof(uint16_t));
    const TouchReport neutralTouch{0, 0, 0, 0, 0, 1, 0, 0, 0};
    const bool touchReleased = !reports_[Touch].isSubscribed(handle) ||
        neutralize(Touch, handle, reinterpret_cast<const uint8_t *>(&neutralTouch),
                   sizeof(TouchReport));
    if (!mouseReleased || !consumerReleased || !touchReleased || epoch != epoch_.load()) {
      return false;
    }
    armedEpoch_ = epoch;
    return true;
  }

  bool send(Report report, const void *value, size_t size) {
    const uint32_t handle = peer_.load();
    if (armedEpoch_ != epoch_.load() || !encryptedOwner(handle) ||
        !reports_[report].notify(handle, static_cast<const uint8_t *>(value), size)) {
      armedEpoch_ = 0;
      return false;
    }
    return true;
  }

private:
  static constexpr uint32_t NO_PEER = 0x10000;
  static constexpr size_t kMaxReportBytes =
      sizeof(hid_mouse_report_t) > sizeof(TouchReport) ? sizeof(hid_mouse_report_t)
                                                       : sizeof(TouchReport);
  mutable std::mutex stateMux_;
  Preferences preferences_;
  obot::PairingWindow pairing_;
  BLEServer server_;
  BLECharacteristic reports_[Touch + 1];
  std::atomic<uint32_t> peer_{NO_PEER};
  std::atomic<uint32_t> authorized_{NO_PEER};
  std::atomic<uint32_t> handshakeStarted_{0};
  std::atomic<uint32_t> epoch_{1};
  std::atomic<uint32_t> linkEpoch_{1};
  std::atomic<bool> pruneBonds_{false};
  std::atomic<bool> unpairing_{false};
  std::atomic<bool> reAdvertisePending_{false};
  std::atomic<bool> advertisingSuppressed_{false};
  bool advertisingWanted_ = false;
  uint32_t lastAdvAttemptMs_ = 0;
  uint32_t advEarliestMs_ = 0;
  uint32_t advBackoffMs_ = 0;
  std::string deviceName_ = "AI Fei-000000";
  uint32_t armedEpoch_ = 0;

  void initReport(Report report, size_t size) {
    uint8_t zeros[kMaxReportBytes] = {};
    reports_[report].setValue(zeros, size);
    reports_[report].onSubscribe(
        [this, report](BLECharacteristic &, const BLEConnInfo &peer, uint16_t flags) {
          // A newly subscribed touch endpoint must receive a neutral report
          // before it can receive a gesture.
          if (peer.getHandle() == peer_.load() && (report == Touch || !(flags & 1))) ++epoch_;
        });
  }

  void pruneUnauthorizedBonds() {
    std::string owner;
    {
      std::lock_guard<std::mutex> lock(stateMux_);
      owner = pairing_.owner();
    }
    auto security = BLE.getSecurity();
    const auto bonded = security.getBondedDevices();
    for (const auto &addr : bonded) {
      if (owner.empty() || owner != addr.toString().c_str()) {
        security.deleteBond(addr);
      }
    }
  }

  bool encryptedOwner(uint32_t handle) const {
    return handle != NO_PEER && authorized_.load() == handle && server_.getConnInfo(handle).isEncrypted();
  }

  bool linkReady(uint32_t handle) const {
    return encryptedOwner(handle) &&
           reports_[Mouse].isSubscribed(handle) &&
           reports_[Consumer].isSubscribed(handle);
  }

  bool neutralize(Report report, uint32_t handle, const uint8_t *value, size_t size) {
    return reports_[report].isSubscribed(handle) && reports_[report].notify(handle, value, size);
  }
};

class BleMouse {
public:
  explicit BleMouse(BleHid &hid) : hid_(hid) {}

  void move(int8_t x, int8_t y, int8_t wheel = 0, int8_t pan = 0) {
    const hid_mouse_report_t report{buttons_, x, y, wheel, pan};
    hid_.send(BleHid::Mouse, &report, sizeof(report));
  }
  void press(uint8_t buttons) { buttons_ |= buttons; move(0, 0); }
  void release(uint8_t buttons) { buttons_ &= ~buttons; move(0, 0); }
  bool pressed() const { return buttons_ != 0; }
  void clear() { buttons_ = 0; }

private:
  BleHid &hid_;
  uint8_t buttons_ = 0;
};

class BleTouch {
public:
  static constexpr uint16_t FULL = 32767;
  explicit BleTouch(BleHid &hid) : hid_(hid) {}

  void moveTo(long x, long y) {
    x_ = static_cast<uint16_t>(constrain(x, 0, FULL));
    y_ = static_cast<uint16_t>(constrain(y, 0, FULL));
    if (pressed_) send(0x01);
  }
  void press() {
    pressed_ = true;
    send(0x01);
  }
  void release() {
    if (!pressed_ && !pressed2_) return;
    pressed_ = false;
    pressed2_ = false;
    send(0x00);
  }
  // Two-finger pinch frame: both contacts down at the given positions.
  void pressTwo(long x0, long y0, long x1, long y1) {
    x_ = static_cast<uint16_t>(constrain(x0, 0, FULL));
    y_ = static_cast<uint16_t>(constrain(y0, 0, FULL));
    x2_ = static_cast<uint16_t>(constrain(x1, 0, FULL));
    y2_ = static_cast<uint16_t>(constrain(y1, 0, FULL));
    pressed_ = true;
    pressed2_ = true;
    sendTwo();
  }
  void moveTwo(long x0, long y0, long x1, long y1) {
    if (!pressed2_) return;
    x_ = static_cast<uint16_t>(constrain(x0, 0, FULL));
    y_ = static_cast<uint16_t>(constrain(y0, 0, FULL));
    x2_ = static_cast<uint16_t>(constrain(x1, 0, FULL));
    y2_ = static_cast<uint16_t>(constrain(y1, 0, FULL));
    sendTwo();
  }
  void releaseTwo() {
    if (!pressed_ && !pressed2_) return;
    pressed_ = false;
    pressed2_ = false;
    sendTwo();
  }
  void clear() { pressed_ = false; pressed2_ = false; }
  bool pressed() const { return pressed_ || pressed2_; }

private:
  void send(uint8_t flags) {
    const BleHid::TouchReport report{flags, 0, x_, y_,
                                     static_cast<uint8_t>(pressed2_ ? 1 : 0), static_cast<uint8_t>(1), x2_, y2_,
                                     static_cast<uint8_t>((pressed_ ? 1 : 0) + (pressed2_ ? 1 : 0))};
    hid_.send(BleHid::Touch, &report, sizeof(report));
  }
  void sendTwo() {
    const BleHid::TouchReport report{static_cast<uint8_t>(pressed_ ? 1 : 0), static_cast<uint8_t>(0), x_, y_,
                                     static_cast<uint8_t>(pressed2_ ? 1 : 0), static_cast<uint8_t>(1), x2_, y2_,
                                     static_cast<uint8_t>((pressed_ ? 1 : 0) + (pressed2_ ? 1 : 0))};
    hid_.send(BleHid::Touch, &report, sizeof(report));
  }
  BleHid &hid_;
  uint16_t x_ = 0;
  uint16_t y_ = 0;
  uint16_t x2_ = 0;
  uint16_t y2_ = 0;
  bool pressed_ = false;
  bool pressed2_ = false;
};

class BleConsumer {
public:
  explicit BleConsumer(BleHid &hid) : hid_(hid) {}
  void press(uint16_t usage) {
    const uint8_t report[] = {static_cast<uint8_t>(usage), static_cast<uint8_t>(usage >> 8)};
    hid_.send(BleHid::Consumer, report, sizeof(report));
  }
  void release() { press(0); }

private:
  BleHid &hid_;
};
