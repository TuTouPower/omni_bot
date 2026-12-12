// AI Fei unified ESP32-S3 pointer-only HID and voice firmware.
//
// Always builds the single three-path pointer firmware (usb_abs / ble_abs / ble_rel)
// without any physical keyboard HID descriptor so Android keeps its soft keyboard.
// Wi-Fi TCP debugging is opt-in via ENABLE_WIFI_DEBUG=1. Build with esp32:esp32@4.0.0.

#include <Arduino.h>
#ifndef ENABLE_WIFI_DEBUG
#define ENABLE_WIFI_DEBUG 0
#endif

#ifndef ENABLE_VOICE
#define ENABLE_VOICE 1
#endif

#if ENABLE_WIFI_DEBUG
#include <WiFi.h>
#include <ESPmDNS.h>
#endif

#include <esp_task_wdt.h>
#include <USB.h>
#include <USBHIDConsumerControl.h>
#include <tusb.h>
#include "abs_mouse.h"
#include "audio.h"
#include "ble_hid.h"
#include "control_session.h"
#include "dual_hid.h"
#include "gatt_control.h"
#include "ota_service.h"
#include "pairing_window.h"
#include "protocol.h"
#include "routing.h"
#include "usb_cdc.h"
#include "wake_commands.h"

#if ENABLE_VOICE
#include "voice_service.h"
static_assert(ARDUINO_RUNNING_CORE == 1, "HID loop must use core 1");
#endif

#if __has_include("secrets.h")
#include "secrets.h"
#elif ENABLE_WIFI_DEBUG
#error "Wi-Fi debugging requires secrets.h"
#endif

#ifndef HID_TOKEN
#define HID_TOKEN ""
#endif

static BleHid bleHid;
static BleGattControl gatt;
static BleOtaService ota;
static obot::UsbCdcControl usbControl(HID_TOKEN);
static bool usbControlReady = false;
static bool subsystemsReady = false;
static uint32_t controlLink = 0;
static bool bleAbsEnabled = true;
static obot::ActivePath lastActivePath = obot::ActivePath::kUsbAbs;
#if ENABLE_VOICE
static VoiceService voice(bleHid);
static bool voiceReady = false;
// Which channel owns the deferred wake_set reply: the audio task answers later,
// so the pending request has to remember where to write it.
enum class WakeReplyChannel { kBleGatt, kUsbCdc };
struct PendingWakeReply {
  String id;
  uint16_t handle = 0;
  uint32_t link = 0;
  uint32_t session = 0;
  WakeReplyChannel channel = WakeReplyChannel::kBleGatt;
};
static PendingWakeReply wakeReply;
// Defined with the GATT wake handler below; USB CDC shares it for wake_set so
// both channels validate and defer identically.
String requestWakeChange(const obot::Command &command, const String &id, uint16_t handle,
                         uint32_t link, WakeReplyChannel channel);
#else
static obot::PairingResetButton resetButton;
#endif
static DualMouse mouse(bleHid);
static DualConsumer consumer(bleHid);
#ifdef OBOT_HOST_TEST
// Native-test seam: a real unplug clears held pointer state without emitting a
// report, so host probes read the local state instead of the USB bus.
bool testPointerHeld() { return mouse.pressed(); }
#endif

static const int STEP = 10;
static const int STEP_MS = 8;
static const uint32_t REL_MOVE_BUDGET_MS = 1500;
static const long SWIPE_REPORT_FLOOR_MS = 2;
static const long BLE_SWIPE_REPORT_FLOOR_MS = 12;
static const int HOME_REPORTS = 25;
static const int HOME_STEP_MAX = 127;
static const uint32_t WATCHDOG_MS = 8000;
static const uint32_t AUTH_TIMEOUT_MS = 3000;
static const uint16_t AC_HOME = 0x0223;
static const uint16_t AC_BACK = 0x0224;

#if ENABLE_WIFI_DEBUG
WiFiServer server(HID_PORT);
WiFiClient client;
WiFiClient candidate;
obot::LineAccumulator inputBuffer;
obot::LineAccumulator candidateBuffer;
uint32_t candidateStarted = 0;
uint32_t lastWifiTry = 0;
bool authenticated = false;
#endif
uint32_t holdUntil = 0;
uint32_t lastStatus = 0;
uint32_t lastNotifiedLink = 0;
bool lastNotifiedBleReady = false;
obot::ActivePath lastNotifiedPath = obot::ActivePath::kUsbAbs;
obot::ControlTransport lastNotifiedTransport = obot::ControlTransport::kNone;
String lastNotifiedMic = "";
bool releasePending = false;
bool usbReleasePending = false;
// Set while a BLE GATT command runs, so shared input helpers do not require a
// Wi-Fi TCP client to be connected.
static uint32_t gattCommandLink = 0;
struct GattCommandScope {
  explicit GattCommandScope(uint32_t link) { gattCommandLink = link; }
  ~GattCommandScope() { gattCommandLink = 0; }
};
uint32_t lastBleRelease = 0;

struct RecentReply {
  String id;
  String reply;
};
static RecentReply recent[8];
static int recentNext = 0;

void keepReply(const String &id, const String &reply) {
  recent[recentNext] = {id, reply};
  recentNext = (recentNext + 1) % 8;
}

String recentReply(const String &id) {
  if (!id.length() || id.indexOf(' ') >= 0) return "err usage: result ID";
  for (int i = 1; i <= 8; i++) {
    const RecentReply &r = recent[(recentNext - i + 8) % 8];
    if (r.id == id) return "ok " + r.reply;
  }
  return "err unknown id";
}

bool usbReady() {
  if (tud_suspended()) {
    tud_remote_wakeup();
    for (int i = 0; i < 50 && tud_suspended(); i++) delay(10);
  }
  return tud_mounted() && !tud_suspended();
}

void flushSessionRelease();

void wakeUsbIfMounted() {
  if (tud_mounted() && tud_suspended()) {
    usbReady();
    flushSessionRelease();
  }
}

obot::ActivePath activePath() {
  const bool touchAvailable = bleAbsEnabled && bleHid.touchSubscribed();
  return obot::choosePath(tud_mounted() && !tud_suspended(), bleHid.ready(), touchAvailable);
}

bool hidReady() {
  return lastActivePath == obot::ActivePath::kUsbAbs
      ? usbReady() : !releasePending && bleHid.ready();
}

bool controlConnected() {
  if (usbControl.authenticated()) return true;
  if (gattCommandLink) return bleHid.ownerLink() == gattCommandLink;
#if ENABLE_WIFI_DEBUG
  return client.connected() && WiFi.status() == WL_CONNECTED;
#else
  return false;
#endif
}

obot::ControlTransport activeControlTransport() {
  if (usbControl.authenticated()) return obot::ControlTransport::kUsbCdc;
  if (gatt.session().authenticated() && bleHid.ownerLink()) return obot::ControlTransport::kBleGatt;
  return obot::ControlTransport::kNone;
}

bool handleControlDuringGesture();
bool handleUsbControlDuringGesture();

namespace {
enum MoveResult { MOVE_OK, MOVE_ABORTED, MOVE_OVER_BUDGET };

long moveReports(long dx, long dy, int step) {
  return (max(labs(dx), labs(dy)) + step - 1) / step;
}

bool moveWithinBudget(long dx, long dy, int step) {
  return moveReports(dx, dy, step) * STEP_MS <= (long)REL_MOVE_BUDGET_MS;
}

MoveResult movePacedInternal(long dx, long dy, int step, int maxStep) {
  step = constrain(step, (int)obot::kStepMin, maxStep);
  if (!moveWithinBudget(dx, dy, step)) return MOVE_OVER_BUDGET;
  const uint32_t started = millis();
  while (dx || dy) {
    if (!controlConnected()) return MOVE_ABORTED;
    if (activePath() != lastActivePath || handleControlDuringGesture()) return MOVE_ABORTED;
    if (!hidReady()) return MOVE_ABORTED;
    if (millis() - started > REL_MOVE_BUDGET_MS) return MOVE_OVER_BUDGET;
    int sx = constrain(dx, -step, step);
    int sy = constrain(dy, -step, step);
    mouse.move(sx, sy);
    dx -= sx;
    dy -= sy;
    delay(STEP_MS);
  }
  return MOVE_OK;
}

MoveResult movePaced(long dx, long dy, int step = STEP) {
  return movePacedInternal(dx, dy, step, (int)obot::kStepMax);
}
}  // namespace

void releaseAll() {
  // Always clear BLE local software state immediately; neutral BLE reports go out once via bleHid.release().
  mouse.clearBleState();
  if (tud_mounted() && !tud_hid_n_ready(0)) {
    usbReleasePending = true;
  } else {
    mouse.clearUsb();
    consumer.releaseUsb();
    usbReleasePending = false;
  }
  lastBleRelease = millis();
  releasePending = !bleHid.release();
  holdUntil = 0;
#if ENABLE_VOICE
  voice.setGestureActive(false);
#endif
}

void refreshActivePath() {
  const obot::ActivePath path = activePath();
  if (path == lastActivePath) return;
  releaseAll();
  lastActivePath = path;
  mouse.setPath(path);
  consumer.setPath(path);
}

bool handleControlDuringGesture() {
  bool interrupted = false;
  if (gattCommandLink && gatt.interruptQueued(gattCommandLink)) {
    std::string frame;
    uint16_t handle = 0;
    uint32_t link = 0;
    // At most one queue's worth per poll so a writer cannot starve HID timing.
    for (std::size_t i = 0; i < BleGattControl::kQueueCapacity && gatt.takeFrame(&frame, &handle, &link); ++i) {
      if (link != gattCommandLink || !controlConnected()) continue;
      // Only an SMP-encrypted NVS-owner link may use the empty-token hello.
      gatt.session().setLinkAuthorized(link != 0 && link == bleHid.ownerLink());
      const obot::GattFrameResult out = gatt.session().feed(frame, millis());
      const bool isCommand = out.kind == obot::GattFrameResult::Kind::kCommand;
      const bool reset = isCommand && out.command.kind == obot::Kind::kReset;
      if ((out.releaseRequired || reset) && !interrupted) {
        releaseAll();
        interrupted = true;
      }
      if (isCommand) {
        const String id(out.request_id.c_str());
        const String reply = reset ? "ok" : "err gesture busy";
        keepReply(id, reply);
        gatt.notifyReply((id + " " + reply).c_str(), handle);
      } else {
        gatt.notifyReply(out.reply, handle);
      }
    }
  }
  if (handleUsbControlDuringGesture()) interrupted = true;
  return interrupted;
}

String statusJson() {
  String json = "{";
  json += "\"up\":" + String(millis());
#if ENABLE_WIFI_DEBUG
  json += ",\"ip\":\"" + WiFi.localIP().toString() + "\"";
  json += ",\"rssi\":" + String(WiFi.RSSI());
#endif
  json += ",\"heap\":" + String(ESP.getFreeHeap());
  json += ",\"mode\":\"" + String(obot::pathName(lastActivePath)) + "\"";
  json += ",\"transport\":\"" + String(obot::controlTransportName(activeControlTransport())) + "\"";
  json += ",\"usb\":\"" + String(lastActivePath == obot::ActivePath::kUsbAbs ? "ok" : "asleep") + "\"";
  json += ",\"ble\":\"" + String(bleHid.ready() ? "ok" : "unavailable") + "\"";
  json += ",\"ble_abs\":true";
  json += ",\"path_guard\":true";
  json += ",\"keyboard\":false";
#if ENABLE_VOICE
  json += ",\"mic\":\"" + String(voice.micStatusName()) + "\"";
#else
  json += ",\"mic\":\"absent\"";
#endif
  json += ",\"ble_paired\":" + String(bleHid.paired() ? "true" : "false");
  json += ",\"pairing_window_open\":" + String(bleHid.pairingWindowOpen() ? "true" : "false");
  json += ",\"pairing_window_remaining_sec\":" + String(bleHid.pairingWindowRemainingSec());
  json += ",\"board_id\":\"" + String(bleHid.deviceName().c_str()) + "\"";
  json += ",\"fw_version\":\"" + String(OBOT_FW_VERSION) + "\"";
  json += ",\"ota_slot\":\"" + ota.slotName() + "\"";
  json += ",\"ota_active\":" + String(ota.active() ? "true" : "false");
  json += "}";
  return json;
}

bool waitWhileControlling(uint32_t duration) {
  const uint32_t start = millis();
  for (;;) {
    if (!controlConnected() || activePath() != lastActivePath || !hidReady() ||
        handleControlDuringGesture()) return false;
    const uint32_t elapsed = millis() - start;
    if (elapsed >= duration) return true;
    delay(std::min<uint32_t>(10, duration - elapsed));
  }
}

String gestureError() {
  return controlConnected() ? "err gesture interrupted" : "err disconnected";
}

String executeRelativeHome() {
  const long span = (long)HOME_REPORTS * HOME_STEP_MAX;
  MoveResult r = movePacedInternal(-span, 0, HOME_STEP_MAX, HOME_STEP_MAX);
  if (r == MOVE_OK) r = movePacedInternal(0, -span, HOME_STEP_MAX, HOME_STEP_MAX);
  if (r != MOVE_OK) {
    releaseAll();
    return !bleHid.ready() ? "err phone ble unavailable" : gestureError();
  }
  if (!bleHid.ready()) return "err phone ble unavailable";
  return "ok";
}

String executeRelativeMove(long dx, long dy, int step) {
  step = constrain(step, (int)obot::kStepMin, (int)obot::kStepMax);
  if (!moveWithinBudget(dx, dy, step)) return "err move exceeds budget";
  const MoveResult result = movePaced(dx, dy, step);
  if (result == MOVE_ABORTED) {
    releaseAll();
    return gestureError();
  }
  if (result == MOVE_OVER_BUDGET) return "err move exceeds budget";
  return "ok";
}

String executeRelativeFlick(long dx, long dy, int step) {
  step = constrain(step, (int)obot::kStepMin, (int)obot::kStepMax);
  if (!moveWithinBudget(dx, dy, step)) return "err flick exceeds budget";
  if (!controlConnected()) return "err disconnected";
  mouse.press(MOUSE_LEFT);
  const MoveResult result = movePaced(dx, dy, step);
  if (result != MOVE_OK) {
    releaseAll();
    return result == MOVE_ABORTED ? gestureError() : "err flick exceeds budget";
  }
  mouse.release(MOUSE_LEFT);
  return "ok";
}

String executeSingleTap(bool bleAbs, long x, long y) {
  mouse.moveTo(x, y);
  if (!waitWhileControlling(bleAbs ? 0 : 60)) return gestureError();
  mouse.pressAtPosition();
  const bool connected = waitWhileControlling(obot::kTapHoldMs);
  mouse.releaseAtPosition();
  if (!connected || !hidReady()) {
    releaseAll();
    return gestureError();
  }
  return "ok";
}

// Two-finger pinch: contacts start symmetrically around the center at
// cx±halfStart and converge/diverge to cx±halfEnd over the duration. Each
// contact coordinate is clamped into the 0..32767 axis before reporting, so
// an off-center pinch near an edge can never overflow the report fields.
String executePinch(long cx, long cy, long halfStart, long halfEnd, long duration) {
  const long x0Start = constrain(cx - halfStart, 0L, (long)AbsMouse::FULL);
  const long x1Start = constrain(cx + halfStart, 0L, (long)AbsMouse::FULL);
  const long x0End = constrain(cx - halfEnd, 0L, (long)AbsMouse::FULL);
  const long x1End = constrain(cx + halfEnd, 0L, (long)AbsMouse::FULL);
  const bool bleAbs = lastActivePath == obot::ActivePath::kBleAbs;
  const long distance = max(labs(x0End - x0Start), labs(x1End - x1Start));
  const long floorMs = bleAbs ? BLE_SWIPE_REPORT_FLOOR_MS : SWIPE_REPORT_FLOOR_MS;
  long reports = 1;
  if (distance > 0) {
    reports = min(moveReports(distance, 0, AbsMouse::MIN_STEP), AbsMouse::MAX_REPORTS);
    reports = min(reports, max(1L, duration / floorMs));
  }
  mouse.pressTwo(x0Start, cy, x1Start, cy);
  const uint32_t started = millis();
  for (long i = 1; i <= reports; i++) {
    mouse.moveTwo(x0Start + (x0End - x0Start) * i / reports, cy,
                  x1Start + (x1End - x1Start) * i / reports, cy);
    const uint32_t target = started + (uint32_t)(duration * i / reports);
    const int32_t remaining = (int32_t)(target - millis());
    if (!waitWhileControlling(std::max<int32_t>(0, remaining))) {
      mouse.releaseTwo();
      return gestureError();
    }
  }
  mouse.releaseTwo();
  return hidReady() ? "ok" : gestureError();
}

// Continuous-contact drag: press at the start, hold still to enter the pickup
// state, slide to the target without ever lifting the tip, settle, release.
// The whole gesture is one press session (Tip Switch stays 1 throughout).
String executeDrag(long x1, long y1, long x2, long y2, long preholdMs, long durationMs) {
  const bool bleAbs = lastActivePath == obot::ActivePath::kBleAbs;
  mouse.moveTo(x1, y1);
  if (!waitWhileControlling(bleAbs ? 0 : 60)) return gestureError();
  mouse.pressAtPosition();
  if (!waitWhileControlling((uint32_t)preholdMs)) {
    mouse.releaseAtPosition();
    return gestureError();
  }
  const uint32_t started = millis();
  const long distance = max(labs(x2 - x1), labs(y2 - y1));
  const long floorMs = bleAbs ? BLE_SWIPE_REPORT_FLOOR_MS : SWIPE_REPORT_FLOOR_MS;
  long reports = 1;
  if (distance > 0) {
    reports = min(moveReports(x2 - x1, y2 - y1, AbsMouse::MIN_STEP), AbsMouse::MAX_REPORTS);
    reports = min(reports, max(1L, durationMs / floorMs));
  }
  for (long i = 1; i <= reports; i++) {
    mouse.moveTo(x1 + (x2 - x1) * i / reports, y1 + (y2 - y1) * i / reports);
    const uint32_t target = started + (uint32_t)(durationMs * i / reports);
    const int32_t remaining = (int32_t)(target - millis());
    if (!waitWhileControlling(std::max<int32_t>(0, remaining))) {
      mouse.releaseAtPosition();
      return gestureError();
    }
  }
  if (!waitWhileControlling(60)) {
    mouse.releaseAtPosition();
    return gestureError();
  }
  mouse.releaseAtPosition();
  return hidReady() ? "ok" : gestureError();
}

String executeRelativeClick() {
  if (!controlConnected()) return "err disconnected";
  mouse.press(MOUSE_LEFT);
  const bool connected = waitWhileControlling(obot::kTapHoldMs);
  mouse.release(MOUSE_LEFT);
  if (!connected || !hidReady()) {
    releaseAll();
    return gestureError();
  }
  return "ok";
}

#if ENABLE_VOICE
namespace {
// Marks a pointer gesture in flight so a short BOOT press becomes a hardware stop.
struct VoiceGestureScope {
  VoiceGestureScope() { voice.setGestureActive(true); }
  // Derive the flag from the actual held pointer state: press_for keeps it set
  // until holdUntil releases, and a bare press stays set until release.
  ~VoiceGestureScope() { voice.setGestureActive(mouse.pressed()); }
};
}  // namespace
#endif

String runInputCommand(const obot::Command &command) {
  using obot::Kind;
  if (!obot::commandAllowed(lastActivePath, command.kind)) return obot::absolutePathError();
#if ENABLE_VOICE
  VoiceGestureScope gestureScope;
#endif
  const long a = command.values[0];
  const long b = command.values[1];
  const long c = command.values[2];
  const bool usbAbs = lastActivePath == obot::ActivePath::kUsbAbs;
  const bool bleAbs = lastActivePath == obot::ActivePath::kBleAbs;

  switch (command.kind) {
    case Kind::kHome:
      if (usbAbs) {
        mouse.moveTo(0, 0);
        return "ok";
      }
      return executeRelativeHome();
    case Kind::kAbs:
      mouse.moveTo(a, b);
      delay(60);
      return "ok";
    case Kind::kTap:
      return executeSingleTap(bleAbs, a, b);
    case Kind::kHold: {
      const long ms = command.count == 3 ? c : 650;
      mouse.moveTo(a, b);
      if (!waitWhileControlling(bleAbs ? 0 : 60)) return gestureError();
      mouse.pressAtPosition();
      const bool connected = waitWhileControlling(ms);
      mouse.releaseAtPosition();
      if (!connected || !hidReady()) return gestureError();
      return "ok";
    }
    case Kind::kSwipe: {
      const long x2 = c;
      const long y2 = command.values[3];
      const long duration = command.count == 5 ? command.values[4] : 350;
      mouse.moveTo(a, b);
      if (!waitWhileControlling(bleAbs ? 0 : 60)) return gestureError();
      const uint32_t started = millis();
      mouse.pressAtPosition();
      const long distance = max(labs(x2 - a), labs(y2 - b));
      const long floorMs = bleAbs ? BLE_SWIPE_REPORT_FLOOR_MS : SWIPE_REPORT_FLOOR_MS;
      long reports = 1;
      if (distance > 0) {
        reports = min(moveReports(x2 - a, y2 - b, AbsMouse::MIN_STEP), AbsMouse::MAX_REPORTS);
        reports = min(reports, max(1L, duration / floorMs));
      }
      for (long i = 1; i <= reports; i++) {
        mouse.moveTo(a + (x2 - a) * i / reports, b + (y2 - b) * i / reports);
        const uint32_t target = started + (uint32_t)(duration * i / reports);
        const int32_t remaining = (int32_t)(target - millis());
        if (!waitWhileControlling(std::max<int32_t>(0, remaining))) {
          mouse.releaseAtPosition();
          return gestureError();
        }
      }
      mouse.releaseAtPosition();
      return hidReady() ? "ok" : gestureError();
    }
    case Kind::kPinch:
      // values: CX CY HALF_START HALF_END DURATION (protocol-validated).
      return executePinch(a, b, c, command.values[3], command.values[4]);
    case Kind::kDrag: {
      const long prehold = command.count >= 5 ? command.values[4] : obot::kDragDefaultPreholdMs;
      const long duration = command.count == 6 ? command.values[5] : obot::kDragDefaultMs;
      return executeDrag(a, b, c, command.values[3], prehold, duration);
    }
    case Kind::kMove:
      if (usbAbs) {
        mouse.move((int)a, (int)b);
        return "ok";
      }
      return executeRelativeMove(a, b, command.count == 3 ? (int)c : STEP);
    case Kind::kFlick:
      if (usbAbs) {
        mouse.press(MOUSE_LEFT);
        mouse.move((int)a, (int)b);
        mouse.release(MOUSE_LEFT);
        return "ok";
      }
      return executeRelativeFlick(a, b, command.count == 3 ? (int)c : 40);
    case Kind::kPress:
      mouse.press(MOUSE_LEFT);
      holdUntil = 0;
      return "ok";
    case Kind::kPressFor:
      mouse.press(MOUSE_LEFT);
      holdUntil = millis() + a;
      if (!holdUntil) holdUntil = 1;
      return "ok";
    case Kind::kRelease:
      mouse.release(MOUSE_LEFT);
      holdUntil = 0;
      return "ok";
    case Kind::kClick:
      return executeRelativeClick();
    case Kind::kScroll:
      if (usbAbs && b != 0) {
        return "err scroll horizontal unsupported in absolute mode";
      }
      mouse.move(0, 0, (int8_t)a, (int8_t)b);
      return "ok";
    case Kind::kType:
    case Kind::kKey:
      return "err keyboard disabled";
    case Kind::kHomescreen:
      consumer.press(AC_HOME);
      delay(40);
      consumer.release();
      return "ok";
    case Kind::kBack:
      consumer.press(AC_BACK);
      delay(40);
      consumer.release();
      return "ok";
    default:
      return "err unknown command";
  }
}

// The wake catalog exists only once the audio task has loaded its models. Every
// control channel asks through this one predicate, so "voice unavailable" and
// "catalog ready" can never disagree between BLE, USB CDC and Wi-Fi TCP.
const obot::audio::WakeSelection *wakeCatalog() {
#if ENABLE_VOICE
  return voiceReady && voice.initialized() ? &voice.selection() : nullptr;
#else
  return nullptr;
#endif
}

// Replies that do not depend on the transport are shared by the Wi-Fi and GATT
// channels, so `result` can replay any command across both.
String runCommonCommand(const obot::Command &command) {
  using obot::Kind;
  if (!command.expectedPath.empty() && command.expectedPath != obot::pathName(lastActivePath)) {
    return "err pointer path changed";
  }
  if (ota.blocksCommand(command.kind)) return "err ota in progress";
  if (command.kind == Kind::kPing) return "ok";
  if (command.kind == Kind::kResult) return recentReply(String(command.text.c_str()));
  if (command.kind == Kind::kStatus) return "ok " + statusJson();
  if (command.kind == Kind::kOtaInfo) return "ok " + ota.infoJson();
  if (command.kind == Kind::kWakeList) {
    return String(obot::audio::wakeCatalogReply(wakeCatalog()).c_str());
  }
  // wake_set needs a transport to defer its reply on, so the channels intercept
  // it before this point; this is the not-ready answer that keeps a voice-less
  // board from reporting `err unknown command`.
  if (command.kind == Kind::kWakeSet && !wakeCatalog()) return "err voice unavailable";
  if (command.kind == Kind::kBleMode) {
    bleAbsEnabled = command.text == "abs";
    refreshActivePath();
    return "ok";
  }
  if (command.kind == Kind::kType || command.kind == Kind::kKey) return "err keyboard disabled";
  return String();
}

bool performControlledUnpair();
void resetControlAfterUnpair();

String runCommand(const obot::Command &command) {
  using obot::Kind;
  wakeUsbIfMounted();
  refreshActivePath();
  const String common = runCommonCommand(command);
  if (common.length()) return common;
  if (command.kind == Kind::kUnpair) {
    return performControlledUnpair() ? "ok" : "err unpair failed";
  }
  if (command.kind == Kind::kReset) {
    releaseAll();
    return "ok";
  }
  if (command.kind == Kind::kOtaBegin || command.kind == Kind::kOtaEnd ||
      command.kind == Kind::kOtaAbort) {
    return "err ota requires ble";
  }
  if (!hidReady()) return "err hid unavailable";
  return runInputCommand(command);
}

// USB CDC control: one native serial link, one authenticated session. Replies
// are `<id> ok|err ...` lines, exactly like the Wi-Fi TCP channel, so the Mac
// client and the phone transport share one protocol.
void replyUsbOverflow(const std::string &line) {
  std::string id;
  std::string rest;
  if (obot::splitRequest(line, &id, &rest)) {
    Serial.println((String(id.c_str()) + " err line too long").c_str());
  } else {
    Serial.println("err line too long");
  }
}

// Every USB CDC answer to a numbered request carries that id back, including
// auth and syntax rejections. The phone transport routes by id, so an untagged
// `err ...` would never reach the waiting command (and an expired USB session
// could not trigger re-authentication).
String usbReplyFrame(const obot::GattFrameResult &out) {
  if (out.request_id.empty()) return String(out.reply.c_str());
  return String(out.request_id.c_str()) + " " + String(out.reply.c_str());
}

void handleUsbLine() {
  const std::string line = usbControl.takeLine();
  if (usbControl.overflowed()) {
    replyUsbOverflow(line);
    return;
  }
  if (line.empty()) return;
  const obot::GattFrameResult out = usbControl.session().feed(line, millis());
  if (out.releaseRequired) releaseAll();
  if (out.kind != obot::GattFrameResult::Kind::kCommand) {
    if (!out.reply.empty()) Serial.println(usbReplyFrame(out).c_str());
    return;
  }
  const String id(out.request_id.c_str());
#if ENABLE_VOICE
  if (out.command.kind == obot::Kind::kWakeSet) {
    const String reply =
        ota.blocksCommand(out.command.kind)
            ? String("err ota in progress")
            : requestWakeChange(out.command, id, 0, 0, WakeReplyChannel::kUsbCdc);
    // An empty reply means the audio task still owns the answer;
    // replyToWakeChange() writes it on this same port with the request id.
    if (!reply.length()) return;
    keepReply(id, reply);
    const String frame = id + " " + reply;
    Serial.println(frame.c_str());
    return;
  }
#endif
  const String reply = runCommand(out.command);
  if (out.command.kind != obot::Kind::kResult) keepReply(id, reply);
  const String frame = id + " " + reply;
  Serial.println(frame.c_str());
}

// Called from HID waiting loops: only `reset`/re-auth may preempt a gesture.
// Any other command is answered with `err gesture busy` and never executed.
bool handleUsbControlDuringGesture() {
  if (!usbControl.attached()) return false;
  bool interrupted = false;
  for (int i = 0; i < 96 && Serial.available() > 0; i++) {
    const int ch = Serial.read();
    if (ch < 0) break;
    if (!usbControl.feed(static_cast<char>(ch))) continue;
    std::string line = usbControl.takeLine();
    if (usbControl.overflowed()) {
      replyUsbOverflow(line);
      continue;
    }
    if (line.empty()) continue;
    const obot::GattFrameResult out = usbControl.session().feed(line, millis());
    // Release first, then still answer the frame: a re-auth (`hello`) mid-gesture
    // must get its `ok hello` like the idle `handleUsbLine()` path does, or the
    // phone's handshake slot waits out its 8s reply timeout.
    if (out.releaseRequired) {
      releaseAll();
      interrupted = true;
    }
    if (out.kind != obot::GattFrameResult::Kind::kCommand) {
      if (!out.reply.empty()) Serial.println(usbReplyFrame(out).c_str());
      continue;
    }
    const String id(out.request_id.c_str());
    if (out.command.kind == obot::Kind::kReset) {
      releaseAll();
      keepReply(id, "ok");
      const String frame = id + " ok";
      Serial.println(frame.c_str());
      interrupted = true;
    } else {
      const String frame = id + " err gesture busy";
      Serial.println(frame.c_str());
    }
  }
  return interrupted;
}

void serviceUsbControl() {
  const bool wired = tud_mounted() && !tud_suspended();
  if (wired && !usbControl.attached()) {
    usbControl.attach();
    usbControlReady = true;
  } else if (!wired && usbControlReady) {
    // Unplug or bus suspend: drop the session and release every held input
    // immediately; neutral USB reports flush once the bus is ready again.
    usbControl.detach();
    usbControlReady = false;
    releaseAll();
#if ENABLE_VOICE
    // A pending wake switch must not answer a host that is no longer there.
    if (wakeReply.channel == WakeReplyChannel::kUsbCdc) wakeReply = {};
#endif
  }
  if (!wired) return;
  for (int i = 0; i < 96 && Serial.available() > 0; i++) {
    const int ch = Serial.read();
    if (ch < 0) break;
    if (usbControl.feed(static_cast<char>(ch))) handleUsbLine();
  }
}

void flushSessionRelease() {
  if (usbReleasePending) {
    if (!tud_mounted()) {
      usbReleasePending = false;
    } else if (!tud_hid_n_ready(0)) {
      if (tud_suspended()) tud_remote_wakeup();
    } else {
      mouse.clearUsb();
      consumer.releaseUsb();
      usbReleasePending = !tud_hid_n_ready(0);
    }
  }
  // The first neutral reports must be sent before ready() can become true.
  if (!bleHid.canRelease()) {
    releasePending = false;
    return;
  }
  if ((!bleHid.ready() || releasePending) && millis() - lastBleRelease >= 20) {
    lastBleRelease = millis();
    releasePending = !bleHid.release();
  }
}

#if ENABLE_WIFI_DEBUG
void disconnectClient() {
  client.stop();
  authenticated = false;
  inputBuffer.reset();
  releasePending = true;
  releaseAll();
}

void discardCandidate() {
  candidate.stop();
  candidateBuffer.reset();
}

void serviceCandidate() {
  if (!candidate.connected() || millis() - candidateStarted >= AUTH_TIMEOUT_MS) {
    discardCandidate();
  }

  WiFiClient incoming = server.accept();
  if (incoming) {
    if (candidate.connected()) {
      incoming.stop();
    } else {
      candidate = incoming;
      candidate.setNoDelay(true);
      candidateStarted = millis();
    }
  }

  while (candidate.available()) {
    int ch = candidate.read();
    if (ch < 0) return;
    const obot::LineAccumulator::Status status = candidateBuffer.feed(static_cast<char>(ch));
    if (status == obot::LineAccumulator::Status::kPending) continue;
    const std::string hello = candidateBuffer.line();
    candidateBuffer.reset();
    const std::string expected = std::string("hello ") + HID_TOKEN;
    if (status == obot::LineAccumulator::Status::kOverflow || hello != expected) {
      candidate.println("err auth");
      discardCandidate();
      // 无活动会话时的防御性释放保持既有行为；有会话时不得改动旧输入状态。
      if (!authenticated) releaseAll();
      return;
    }

    // Only an authenticated peer may replace the current owner.
    if (authenticated) disconnectClient();
    if (usbReleasePending) {
      candidate.println("err usb release pending");
      discardCandidate();
      return;
    }
    client = candidate;
    candidate = WiFiClient();
    inputBuffer.reset();
    authenticated = true;
    client.println("ok hello");
    Serial0.println("client authenticated");
    return;
  }
}

void processLine(const std::string &line, bool overflow) {
  if (line.empty() && !overflow) return;
  if (overflow) {
    std::string id;
    std::string rest;
    if (obot::splitRequest(line, &id, &rest)) {
      client.println(String(id.c_str()) + " err line too long");
    } else {
      client.println("err line too long");
    }
    return;
  }
  std::string id;
  std::string rest;
  if (!obot::splitRequest(line, &id, &rest)) {
    client.println("err missing request id");
    return;
  }
  const obot::Parsed parsed = obot::parseGuardedCommand(rest);
  const String request_id(id.c_str());
  uint32_t started = millis();
  String reply = parsed.ok ? runCommand(parsed.command)
                           : "err " + String(parsed.error.c_str());
  if (rest.rfind("result", 0) != 0) keepReply(request_id, reply);
  client.println(request_id + " " + reply);
  if (millis() - started > 1000) client.println("warn slow " + String(millis() - started));
}
#endif

// BLE GATT commands share the Wi-Fi command semantics but are validated by the
// GATT session state machine before they reach here.
String runGattCommand(const obot::Command &command, const String &request_id, uint32_t link,
                      uint16_t handle = 0) {
  GattCommandScope scope(link);
  wakeUsbIfMounted();
  refreshActivePath();
  String reply = runCommonCommand(command);
  if (!reply.length()) {
    if (command.kind == obot::Kind::kUnpair) {
      releaseAll();
      reply = bleHid.clearStoredOwner() ? "ok" : "err unpair failed";
    } else if (command.kind == obot::Kind::kReset) {
      releaseAll();
      reply = "ok";
    } else if (command.kind == obot::Kind::kOtaBegin) {
      releaseAll();
#if ENABLE_VOICE
      voice.setOtaBusy(true);
#endif
      reply = ota.beginOta(static_cast<uint32_t>(command.values[0]), command.text,
                           static_cast<uint32_t>(command.values[1]), link, handle);
      if (!reply.startsWith("ok")) {
#if ENABLE_VOICE
        voice.setOtaBusy(false);
#endif
      }
    } else if (command.kind == obot::Kind::kOtaEnd) {
      reply = ota.endOta(link);
      if (!reply.startsWith("ok")) {
#if ENABLE_VOICE
        voice.setOtaBusy(false);
#endif
      }
    } else if (command.kind == obot::Kind::kOtaAbort) {
      if (ota.rebooting()) {
        reply = "err ota rebooting";
      } else {
        ota.abortOta();
#if ENABLE_VOICE
        voice.setOtaBusy(false);
#endif
        reply = "ok";
      }
    } else if (!hidReady()) {
      reply = "err hid unavailable";
    } else {
      reply = runInputCommand(command);
    }
  }
  if (command.kind != obot::Kind::kResult) keepReply(request_id, reply);
  return reply;
}

#if ENABLE_VOICE
// wake_set runs on the audio task, so the reply is deferred: the caller gets ""
// and replyToWakeChange() writes it once the swap reports back. BLE GATT and USB
// CDC share this validation, so their answers cannot drift.
String requestWakeChange(const obot::Command &command, const String &id, uint16_t handle,
                         uint32_t link, WakeReplyChannel channel) {
  int index = -1;
  const String reply = String(obot::audio::planWakeSwitch(wakeCatalog(), command.text,
                                                          wakeReply.id.length() != 0, &index)
                                  .c_str());
  if (reply.length()) return reply;
  wakeReply = {id, handle, link,
               channel == WakeReplyChannel::kBleGatt ? gatt.session().epoch() : 0, channel};
  voice.request(index);
  return String();
}

void replyToWakeChange(uint32_t link) {
  const int result = voice.takeResult();
  if (result < 0) return;

  using obot::audio::WakeChange;
  String reply;
  switch (static_cast<WakeChange>(result)) {
    case WakeChange::kOk: reply = "ok"; break;
    case WakeChange::kUnavailable: reply = "err unknown wake word"; break;
    case WakeChange::kLoadFailed: reply = "err wake model load failed"; break;
    case WakeChange::kSaveFailed: reply = "err wake choice save failed"; break;
  }
  if (wakeReply.channel == WakeReplyChannel::kUsbCdc) {
    // The USB host may have unplugged or re-authenticated while the audio task
    // swapped models; only answer a live, authenticated cable session.
    if (wakeReply.id.length() && usbControl.attached() && usbControl.authenticated()) {
      keepReply(wakeReply.id, reply);
      const String frame = wakeReply.id + " " + reply;
      Serial.println(frame.c_str());
    }
  } else if (wakeReply.link == link && wakeReply.session == gatt.session().epoch() &&
             gatt.session().authenticated()) {
    keepReply(wakeReply.id, reply);
    const String frame = wakeReply.id + " " + reply;
    gatt.notifyReply(frame.c_str(), wakeReply.handle);
  }
  wakeReply = {};
}
#endif

static_assert(obot::kAxisMax == AbsMouse::FULL, "protocol axis range must match AbsMouse::FULL");
static_assert(obot::kRelativeMax == AbsMouse::MAX_MOVE,
              "protocol relative range must match AbsMouse::MAX_MOVE");

void resetControlAfterUnpair() {
  gatt.onDisconnect();
  controlLink = 0;
  lastNotifiedLink = 0;
  lastNotifiedBleReady = false;
#if ENABLE_VOICE
  wakeReply = {};
#endif
}

bool performControlledUnpair() {
  releaseAll();
  if (!bleHid.unpair()) return false;
  resetControlAfterUnpair();
  return true;
}

extern "C" bool verifyRollbackLater() { return true; }

void setup() {
  // The native USB CDC port is the wired control channel, so diagnostics go to
  // UART0 (Serial0) and never interleave with `<id> ok|err` protocol replies.
  Serial.begin(115200);
  Serial0.begin(115200);
  Serial0.println(obot::kFirmwareMeta);
#if !ENABLE_VOICE
  pinMode(obot::kPinResetButton, INPUT_PULLUP);
  pinMode(obot::audio::kPinBoot, INPUT_PULLUP);
#endif
  ota.initBootState();
  bool gattOk = false;
  bool otaOk = false;
  const bool bleOk = bleHid.begin([&gattOk, &otaOk](BLEServer server) {
    gattOk = gatt.begin(server, HID_TOKEN, [](const BLEConnInfo &peer) {
      return bleHid.ownerLink(peer);
    });
    if (!gattOk) log_e("BLE GATT control init failed");
    otaOk = ota.begin(server, [](const BLEConnInfo &peer) {
      return bleHid.ownerLink(peer);
    });
    if (!otaOk) log_e("BLE GATT OTA init failed");
#if ENABLE_VOICE
    voiceReady = voice.begin(server);
#endif
  });
  if (!bleOk) log_e("BLE HID initialization failed");
  mouse.begin();
  consumer.begin();
  USB.productName("AI Fei HID");
  USB.begin();

  esp_task_wdt_config_t wdt = {.timeout_ms = WATCHDOG_MS, .idle_core_mask = 0, .trigger_panic = true};
  esp_task_wdt_reconfigure(&wdt);
  esp_task_wdt_add(NULL);

#if ENABLE_VOICE
  if (!voiceReady || !voice.start()) {
    voiceReady = false;
    log_e("Voice service initialization failed");
  }
  subsystemsReady = bleOk && gattOk && otaOk && voiceReady;
#else
  subsystemsReady = bleOk && gattOk && otaOk;
#endif
#if ENABLE_WIFI_DEBUG
  WiFi.mode(WIFI_STA);
  WiFi.setAutoReconnect(true);
  WiFi.begin(WIFI_SSID, WIFI_PASS);
  uint32_t started = millis();
  while (WiFi.status() != WL_CONNECTED && millis() - started < 20000) {
    delay(250);
    esp_task_wdt_reset();
    Serial0.print('.');
  }
  Serial0.println();
  if (WiFi.status() == WL_CONNECTED) {
    Serial0.println("Wi-Fi " + WiFi.localIP().toString());
    if (MDNS.begin("obot-hid")) MDNS.addService("obot-hid", "tcp", HID_PORT);
  } else {
    Serial0.println("Wi-Fi not connected; will retry");
  }
  server.begin();
  server.setNoDelay(true);
#endif
}

void abortReceivingOta() {
  if (!ota.receiving()) return;
  ota.abortOta();
#if ENABLE_VOICE
  voice.setOtaBusy(false);
#endif
}

void processGattControlFrames(uint32_t link) {
  std::string frame;
  uint16_t handle = 0;
  uint32_t frameLink = 0;
  while (gatt.takeFrame(&frame, &handle, &frameLink)) {
    if (!link || frameLink != link || link != bleHid.ownerLink()) continue;
    // Only an SMP-encrypted NVS-owner link may use the empty-token hello.
    gatt.session().setLinkAuthorized(true);
    const obot::GattFrameResult out = gatt.session().feed(frame, millis());
    if (out.releaseRequired) {
      abortReceivingOta();
      releaseAll();
    }
    if (out.kind != obot::GattFrameResult::Kind::kCommand) {
      if (link == bleHid.ownerLink()) gatt.notifyReply(out.reply, handle);
      continue;
    }
    const String id(out.request_id.c_str());
    String reply;
#if ENABLE_VOICE
    if (out.command.kind == obot::Kind::kWakeSet) {
      reply = ota.blocksCommand(out.command.kind)
                  ? String("err ota in progress")
                  : requestWakeChange(out.command, id, handle, link, WakeReplyChannel::kBleGatt);
      if (!reply.length()) continue;
      keepReply(id, reply);
    } else
#endif
    {
      reply = runGattCommand(out.command, id, link, handle);
    }
    const bool committedUnpair = out.command.kind == obot::Kind::kUnpair && reply == "ok";
    const bool stillConnected = link == bleHid.ownerLink();
    if (stillConnected) {
      const String numbered = id + " " + reply;
      gatt.notifyReply(numbered.c_str(), handle);
      if (committedUnpair) delay(60);
    } else {
      releaseAll();
    }
    if (committedUnpair) {
      bleHid.finishUnpair();
      resetControlAfterUnpair();
      break;
    }
    if (!stillConnected) break;
  }
}

// While the native USB bus is mounted and not suspended the active path is
// usb_abs, so the cable already carries control and HID input; the radio stays
// silent until the board is unplugged or the bus suspends.
bool wiredAdvertisingSuppressed() {
  const bool wired = tud_mounted() && !tud_suspended();
  if (!wired) return false;
  return usbControl.authenticated() || activePath() == obot::ActivePath::kUsbAbs;
}

void loop() {
  esp_task_wdt_reset();
  bleHid.setAdvertisingSuppressed(wiredAdvertisingSuppressed());
  bleHid.service();
#if ENABLE_VOICE
  ota.pollBootConfirm(subsystemsReady, voiceReady && voice.initialized());
  if (voice.consumeUnpairRequest()) {
    performControlledUnpair();
  }
#else
  ota.pollBootConfirm(subsystemsReady, true);
  if (resetButton.poll(
          digitalRead(obot::kPinResetButton) == LOW ||
              digitalRead(obot::audio::kPinBoot) == LOW,
          false, false, millis())) {
    performControlledUnpair();
  }
#endif
  const uint32_t link = bleHid.ownerLink();
  if (controlLink != link) {
    if (controlLink) releaseAll();
    abortReceivingOta();
    gatt.onDisconnect();
    controlLink = link;
#if ENABLE_VOICE
    if (!link) {
      voice.setTaskRunning(false);
      voice.setPhoneMicForced(false);
    }
#endif
  }
#if ENABLE_VOICE
  if (voice.consumeEmergencyStop()) {
    voice.setTaskRunning(false);
    releaseAll();
    if (link) gatt.notifyStatus("{\"event\":\"button_stop\"}");
  } else if (voice.consumeMicRequest()) {
    if (link) gatt.notifyStatus("{\"event\":\"button_mic\"}");
  }
#endif
  if (gatt.session().timedOut(millis())) {
    abortReceivingOta();
    gatt.onDisconnect();
  }
  if (gatt.session().consumeRelease()) releaseAll();

  ota.pollTransfer(
      link, [&]() { gatt.session().touch(millis()); },
      [&]() {
#if ENABLE_VOICE
        voice.setOtaBusy(false);
#endif
      });
  ota.pollReboot([&]() {
    bleHid.disconnectOwner();
    delay(80);
  });

  refreshActivePath();
  flushSessionRelease();
  serviceUsbControl();
  bleHid.setAdvertisingSuppressed(wiredAdvertisingSuppressed());

#if ENABLE_VOICE
  replyToWakeChange(link);
#endif
  processGattControlFrames(link);

  if (holdUntil && (int32_t)(millis() - holdUntil) >= 0) {
    mouse.release(MOUSE_LEFT);
    holdUntil = 0;
#if ENABLE_VOICE
    voice.setGestureActive(mouse.pressed());
#endif
  }

  const bool currentBleReady = bleHid.ready();
#if ENABLE_VOICE
  const String currentMic = String(voice.micStatusName());
#else
  const String currentMic = "absent";
#endif
  const bool statusChanged = (link != lastNotifiedLink) ||
                             (currentBleReady != lastNotifiedBleReady) ||
                             (lastActivePath != lastNotifiedPath) ||
                             (activeControlTransport() != lastNotifiedTransport) ||
                             (currentMic != lastNotifiedMic);
  if (link && (statusChanged || millis() - lastStatus >= 1000)) {
    lastStatus = millis();
    lastNotifiedLink = link;
    lastNotifiedBleReady = currentBleReady;
    lastNotifiedPath = lastActivePath;
    lastNotifiedTransport = activeControlTransport();
    lastNotifiedMic = currentMic;
    const String json = statusJson();
    gatt.notifyStatus(json.c_str());
  } else if (!link) {
    lastNotifiedLink = 0;
    lastNotifiedBleReady = false;
    lastNotifiedMic = "";
  }

#if ENABLE_WIFI_DEBUG
  if (WiFi.status() != WL_CONNECTED) {
    if (authenticated) disconnectClient();
    discardCandidate();
    if (millis() - lastWifiTry > 5000) {
      lastWifiTry = millis();
      WiFi.reconnect();
    }
    delay(50);
    return;
  }

  if (authenticated && !client.connected()) disconnectClient();
  serviceCandidate();
  if (!authenticated) {
    delay(20);
    return;
  }

  while (client.available()) {
    const obot::LineAccumulator::Status status = inputBuffer.feed(client.read());
    if (status == obot::LineAccumulator::Status::kPending) continue;
    processLine(inputBuffer.line(), status == obot::LineAccumulator::Status::kOverflow);
    inputBuffer.reset();
  }

  static uint32_t lastTcpStatus = 0;
  if (millis() - lastTcpStatus >= 1000) {
    lastTcpStatus = millis();
    client.println("status " + statusJson());
  }
#else
  delay(1);
#endif
}
