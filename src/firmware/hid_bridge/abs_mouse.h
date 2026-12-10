// USB HID Digitizer Multi-Touch Touchscreen + separated Relative Wheel device
// for ESP32-S3. Exposes two top-level collections so Android EventHub
// classifies the primary device as DIRECT TOUCH | TOUCH_MT (0..32767) and
// routes vertical wheel ticks through a Consumer-wrapped Mouse Physical
// collection without turning the touchscreen into ROTARY_ENCODER or adding keys.
#pragma once

#include <cstring>

#include "USBHID.h"

class AbsMouse : public USBHIDDevice {
 public:
  static constexpr uint16_t FULL = 32767;
  static constexpr int MOVE_SCALE = 50;
  static constexpr long MAX_MOVE = FULL / MOVE_SCALE + 1;
  static constexpr int MIN_STEP = 64;
  static constexpr long MAX_REPORTS = 250;

  static constexpr uint8_t REPORT_ID_TOUCH = 10;
  static constexpr uint8_t REPORT_ID_TOUCH_MAX = 11;
  static constexpr uint8_t REPORT_ID_WHEEL = 12;
  static constexpr uint8_t MAX_CONTACTS = 2;

  // MT Protocol B two-slot report: slot 0 then slot 1 (Tip Switch, Contact
  // Identifier, X, Y each), then Contact Count = active contacts (0..2).
  // Single-touch traffic keeps slot 1 Tip Switch=0 with Contact Count 1 down /
  // 0 up; pinch frames report both slots Tip Switch=1 with Contact Count 2.
  struct __attribute__((packed)) TouchReport {
    uint8_t flags;         // slot 0 bit 0 = Tip Switch
    uint8_t contactId;     // slot 0 identifier (0)
    uint16_t x;            // slot 0 0..32767 absolute X
    uint16_t y;            // slot 0 0..32767 absolute Y
    uint8_t flags2;        // slot 1 bit 0 = Tip Switch
    uint8_t contactId2;    // slot 1 identifier (1)
    uint16_t x2;           // slot 1 X
    uint16_t y2;           // slot 1 Y
    uint8_t contactCount;  // active contacts in this frame (0..2)
  };

  struct __attribute__((packed)) WheelReport {
    uint8_t buttons;
    int8_t x;
    int8_t y;
    int8_t wheel;
  };

  AbsMouse() { hid.addDevice(this, sizeof(DESCRIPTOR)); }
  void begin() { hid.begin(); }

  void moveTo(long x, long y) {
    x_ = static_cast<uint16_t>(constrain(x, 0, FULL));
    y_ = static_cast<uint16_t>(constrain(y, 0, FULL));
    if (pressed_) sendTouch(0x01);
  }

  // Two-finger pinch frame: both contacts down at the given positions.
  void pressTwo(long x0, long y0, long x1, long y1) {
    x_ = static_cast<uint16_t>(constrain(x0, 0, FULL));
    y_ = static_cast<uint16_t>(constrain(y0, 0, FULL));
    x2_ = static_cast<uint16_t>(constrain(x1, 0, FULL));
    y2_ = static_cast<uint16_t>(constrain(y1, 0, FULL));
    pressed_ = true;
    pressed2_ = true;
    sendTwoTouch();
  }

  void moveTwo(long x0, long y0, long x1, long y1) {
    if (!pressed2_) return;
    x_ = static_cast<uint16_t>(constrain(x0, 0, FULL));
    y_ = static_cast<uint16_t>(constrain(y0, 0, FULL));
    x2_ = static_cast<uint16_t>(constrain(x1, 0, FULL));
    y2_ = static_cast<uint16_t>(constrain(y1, 0, FULL));
    sendTwoTouch();
  }

  void releaseTwo() {
    if (!pressed_ && !pressed2_) return;
    pressed_ = false;
    pressed2_ = false;
    sendTwoTouch();
  }

  void move(int dx, int dy, int8_t wheel = 0, int8_t = 0) {
    if (dx || dy) {
      moveTo(static_cast<long>(x_) + static_cast<long>(dx) * MOVE_SCALE,
             static_cast<long>(y_) + static_cast<long>(dy) * MOVE_SCALE);
    }
    if (wheel) sendWheel(wheel);
  }

  void press(uint8_t b = 1) {
    if (!b) return;
    pressed_ = true;
    sendTouch(0x01);
  }

  void release(uint8_t b = 1) {
    if (!b || !pressed_) return;
    pressed_ = false;
    sendTouch(0x00);
  }

  // Unconditional USB safety lift on disconnect, mode switch, timeout, or wakeup.
  void clear() {
    pressed_ = false;
    pressed2_ = false;
    sendTouch(0x00);
  }

  void resetState() { pressed_ = false; pressed2_ = false; }

  bool held() const { return pressed_ || pressed2_; }

  uint16_t _onGetDescriptor(uint8_t *buffer) override {
    std::memcpy(buffer, DESCRIPTOR, sizeof(DESCRIPTOR));
    return sizeof(DESCRIPTOR);
  }

  uint16_t _onGetFeature(uint8_t report_id, uint8_t *buffer, uint16_t len) override {
    if (report_id == REPORT_ID_TOUCH_MAX && buffer && len >= 1) {
      buffer[0] = MAX_CONTACTS;
      return 1;
    }
    return 0;
  }

 private:
  static constexpr uint8_t DESCRIPTOR[] = {
    // 1. Multi-touch Digitizer Touch Screen (0..32767 absolute X/Y, MT Protocol B).
    0x05, 0x0D,                    // Usage Page (Digitizers)
    0x09, 0x04,                    // Usage (Touch Screen)
    0xA1, 0x01,                    // Collection (Application)
    0x85, REPORT_ID_TOUCH,         //   Report ID (Touch)
    0x09, 0x22,                    //   Usage (Finger)
    0xA1, 0x02,                    //   Collection (Logical)
    0x09, 0x42,                    //     Usage (Tip Switch)
    0x15, 0x00,                    //     Logical Minimum (0)
    0x25, 0x01,                    //     Logical Maximum (1)
    0x75, 0x01,                    //     Report Size (1)
    0x95, 0x01,                    //     Report Count (1)
    0x81, 0x02,                    //     Input (Data, Var, Abs)
    0x75, 0x07,                    //     Report Size (7)
    0x95, 0x01,                    //     Report Count (1)
    0x81, 0x03,                    //     Input (Const, Var, Abs)
    0x09, 0x51,                    //     Usage (Contact Identifier)
    0x15, 0x00,                    //     Logical Minimum (0)
    0x26, 0xFF, 0x00,              //     Logical Maximum (255)
    0x75, 0x08,                    //     Report Size (8)
    0x95, 0x01,                    //     Report Count (1)
    0x81, 0x02,                    //     Input (Data, Var, Abs)
    0x05, 0x01,                    //     Usage Page (Generic Desktop)
    0x09, 0x30,                    //     Usage (X)
    0x09, 0x31,                    //     Usage (Y)
    0x15, 0x00,                    //     Logical Minimum (0)
    0x26, 0xFF, 0x7F,              //     Logical Maximum (32767)
    0x35, 0x00,                    //     Physical Minimum (0)
    0x46, 0xFF, 0x7F,              //     Physical Maximum (32767)
    0x75, 0x10,                    //     Report Size (16)
    0x95, 0x02,                    //     Report Count (2)
    0x81, 0x02,                    //     Input (Data, Var, Abs)
    0xC0,                          //   End Collection (Logical)
    0x05, 0x0D,                    //   Usage Page (Digitizers) — reset after slot 0 X/Y Generic Desktop
    0x09, 0x22,                    //   Usage (Finger) — slot 1 for pinch
    0xA1, 0x02,                    //   Collection (Logical)
    0x09, 0x42,                    //     Usage (Tip Switch)
    0x15, 0x00,                    //     Logical Minimum (0)
    0x25, 0x01,                    //     Logical Maximum (1)
    0x75, 0x01,                    //     Report Size (1)
    0x95, 0x01,                    //     Report Count (1)
    0x81, 0x02,                    //     Input (Data, Var, Abs)
    0x75, 0x07,                    //     Report Size (7)
    0x95, 0x01,                    //     Report Count (1)
    0x81, 0x03,                    //     Input (Const, Var, Abs)
    0x09, 0x51,                    //     Usage (Contact Identifier)
    0x15, 0x00,                    //     Logical Minimum (0)
    0x26, 0xFF, 0x00,              //     Logical Maximum (255)
    0x75, 0x08,                    //     Report Size (8)
    0x95, 0x01,                    //     Report Count (1)
    0x81, 0x02,                    //     Input (Data, Var, Abs)
    0x05, 0x01,                    //     Usage Page (Generic Desktop)
    0x09, 0x30,                    //     Usage (X)
    0x09, 0x31,                    //     Usage (Y)
    0x15, 0x00,                    //     Logical Minimum (0)
    0x26, 0xFF, 0x7F,              //     Logical Maximum (32767)
    0x35, 0x00,                    //     Physical Minimum (0)
    0x46, 0xFF, 0x7F,              //     Physical Maximum (32767)
    0x75, 0x10,                    //     Report Size (16)
    0x95, 0x02,                    //     Report Count (2)
    0x81, 0x02,                    //     Input (Data, Var, Abs)
    0xC0,                          //   End Collection (Logical)
    0x05, 0x0D,                    //   Usage Page (Digitizers)
    0x09, 0x54,                    //   Usage (Contact Count)
    0x15, 0x00,                    //   Logical Minimum (0)
    0x25, MAX_CONTACTS,            //   Logical Maximum (2)
    0x75, 0x08,                    //   Report Size (8)
    0x95, 0x01,                    //   Report Count (1)
    0x81, 0x02,                    //   Input (Data, Var, Abs)
    0x85, REPORT_ID_TOUCH_MAX,     //   Report ID (TouchMax)
    0x09, 0x55,                    //   Usage (Contact Count Maximum)
    0x15, 0x01,                    //   Logical Minimum (1)
    0x25, MAX_CONTACTS,            //   Logical Maximum (2)
    0x75, 0x08,                    //   Report Size (8)
    0x95, 0x01,                    //   Report Count (1)
    0xB1, 0x02,                    //   Feature (Data, Var, Abs)
    0xC0,                          // End Collection (Application)

    // 2. Separated relative wheel/pointer collection wrapped in Consumer Control
    // so Linux hid-multitouch does not discard or merge it into Touch Screen.
    0x05, 0x0C,                    // Usage Page (Consumer)
    0x09, 0x01,                    // Usage (Consumer Control)
    0xA1, 0x01,                    // Collection (Application)
    0x85, REPORT_ID_WHEEL,         //   Report ID (Wheel)
    0x35, 0x00,                    //   Physical Minimum (0)
    0x45, 0x00,                    //   Physical Maximum (0)
    0x05, 0x01,                    //   Usage Page (Generic Desktop)
    0x09, 0x02,                    //   Usage (Mouse)
    0xA1, 0x00,                    //   Collection (Physical)
    0x05, 0x09,                    //     Usage Page (Button)
    0x19, 0x01,                    //     Usage Minimum (Button 1)
    0x29, 0x05,                    //     Usage Maximum (Button 5)
    0x15, 0x00,                    //     Logical Minimum (0)
    0x25, 0x01,                    //     Logical Maximum (1)
    0x95, 0x05,                    //     Report Count (5)
    0x75, 0x01,                    //     Report Size (1)
    0x81, 0x02,                    //     Input (Data, Var, Abs)
    0x95, 0x01,                    //     Report Count (1)
    0x75, 0x03,                    //     Report Size (3)
    0x81, 0x03,                    //     Input (Const, Var, Abs)
    0x05, 0x01,                    //     Usage Page (Generic Desktop)
    0x09, 0x30,                    //     Usage (X)
    0x09, 0x31,                    //     Usage (Y)
    0x09, 0x38,                    //     Usage (Wheel)
    0x15, 0x81,                    //     Logical Minimum (-127)
    0x25, 0x7F,                    //     Logical Maximum (127)
    0x75, 0x08,                    //     Report Size (8)
    0x95, 0x03,                    //     Report Count (3)
    0x81, 0x06,                    //     Input (Data, Var, Rel)
    0xC0,                          //   End Collection (Physical)
    0xC0,                          // End Collection (Application)
  };

  void sendTouch(uint8_t flags) {
    const TouchReport report{flags, 0, x_, y_,
                             static_cast<uint8_t>(pressed2_ ? 1 : 0), static_cast<uint8_t>(1), x2_, y2_,
                             static_cast<uint8_t>((pressed_ ? 1 : 0) + (pressed2_ ? 1 : 0))};
    hid.SendReport(REPORT_ID_TOUCH, &report, sizeof(report));
  }

  void sendTwoTouch() {
    const TouchReport report{static_cast<uint8_t>(pressed_ ? 1 : 0), static_cast<uint8_t>(0), x_, y_,
                             static_cast<uint8_t>(pressed2_ ? 1 : 0), static_cast<uint8_t>(1), x2_, y2_,
                             static_cast<uint8_t>((pressed_ ? 1 : 0) + (pressed2_ ? 1 : 0))};
    hid.SendReport(REPORT_ID_TOUCH, &report, sizeof(report));
  }

  void sendWheel(int8_t wheel) {
    const WheelReport report{0, 0, 0, wheel};
    hid.SendReport(REPORT_ID_WHEEL, &report, sizeof(report));
  }

  USBHID hid;
  uint16_t x_ = 0;
  uint16_t y_ = 0;
  uint16_t x2_ = 0;
  uint16_t y2_ = 0;
  bool pressed_ = false;
  bool pressed2_ = false;
};
