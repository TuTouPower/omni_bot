"""End-to-end protocol tests against the real unified hid_bridge.ino sketch.

The sketch is compiled as native C++ with an Arduino/BLE shim so the tests drive
processLine, runCommand, path guard enforcement and the byte loop that the board runs.

Retired legacy tests removed in t047 (replaced below by unified pointer-only tests):
- test_type_preserves_whitespace_through_the_sketch / test_type_empty_payload_is_valid /
  test_request_line_at_512_bytes_executes / test_unauthenticated_overlong_request_is_auth_failure:
  depended on the retired USB physical keyboard HID descriptor and `type` execution contract.

Retired legacy tests removed in t055 (moved to Digitizer Touchscreen contract in test_firmware_usb_touch.py):
- test_unauthenticated_overlong_request_is_auth_failure /
  test_tcp_in_mode_enforces_active_path_guard / test_valid_tap_emits_move_press_release:
  asserted the retired 6-byte USB AbsMouse report (`[buttons, x_lo, x_hi, y_lo, y_hi, wheel]`)
  replaced by HID Digitizer Touch Screen (`TouchReport`, `REPORT_ID_TOUCH = 10`).
"""

import shutil
import subprocess
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[2]
FIRMWARE = ROOT / "src" / "firmware" / "hid_bridge"
STUBS = Path(__file__).with_name("firmware_stubs")
PROBE = Path(__file__).with_name("firmware_sketch_probe.cpp")


@pytest.fixture(scope="session")
def probe(tmp_path_factory):
    work = tmp_path_factory.mktemp("firmware_sketch")
    sketch = work / "sketch.cpp"
    shutil.copyfile(FIRMWARE / "hid_bridge.ino", sketch)
    binary = work / "probe"
    subprocess.run(
        [
            "g++",
            "-std=c++17",
            "-Wall",
            "-Wextra",
            "-Werror",
            "-Wno-unused-parameter",
            "-Wno-unused-const-variable",
            "-DENABLE_WIFI_DEBUG=1",
            "-DENABLE_VOICE=0",
            "-DAIOU_HOST_TEST=1",
            "-I",
            str(STUBS),
            "-I",
            str(FIRMWARE),
            str(sketch),
            str(STUBS / "stubs.cpp"),
            str(PROBE),
            "-o",
            str(binary),
        ],
        check=True,
        capture_output=True,
    )
    return binary


def run_scenario(probe, scenario):
    result = subprocess.run([str(probe), scenario], capture_output=True, check=True, timeout=30)
    replies = []
    typed = b""
    reports = []
    keypresses = b""
    release_all = 0
    consumers = b""
    consumer_releases = 0
    for line in result.stdout.decode("ascii").splitlines():
        key, _, value = line.partition("=")
        if key == "reply":
            reply = bytes.fromhex(value).decode("utf-8")
            if not reply.startswith("status "):
                replies.append(reply)
        elif key == "typed":
            typed = bytes.fromhex(value)
        elif key == "report":
            reports.append(bytes.fromhex(value))
        elif key == "keypress":
            keypresses = bytes.fromhex(value)
        elif key == "release_all":
            release_all = int(value)
        elif key == "consumer":
            consumers = bytes.fromhex(value)
        elif key == "consumer_release":
            consumer_releases = int(value)
        elif key == "stalled":
            raise AssertionError(f"sketch stalled with {value} pending bytes")
    assert consumers == b""
    return replies, typed, reports, keypresses, release_all, consumer_releases


def _touch_slots(payload):
    def u16(at):
        return payload[at] | (payload[at + 1] << 8)

    return {
        "tip0": payload[0] & 1,
        "x0": u16(2),
        "y0": u16(4),
        "tip1": payload[6] & 1,
        "x1": u16(8),
        "y1": u16(10),
        "count": payload[12],
    }


def _touch_frames(reports):
    return [_touch_slots(r) for r in reports if len(r) == 13]


def test_pinch_usb_emits_symmetric_two_contact_reports(probe):
    replies, _, reports, _, _, _ = run_scenario(probe, "pinch_usb")
    assert "1 ok" in replies
    frames = _touch_frames(reports)
    assert len(frames) >= 3
    first = frames[0]
    assert (first["tip0"], first["tip1"], first["count"]) == (1, 1, 2)
    assert (first["x0"], first["x1"]) == (14384, 18384)
    assert (first["y0"], first["y1"]) == (12000, 12000)
    last_down = frames[-2]
    assert (last_down["tip0"], last_down["tip1"], last_down["count"]) == (1, 1, 2)
    assert (last_down["x0"], last_down["x1"]) == (11384, 21384)
    lift = frames[-1]
    assert (lift["tip0"], lift["tip1"], lift["count"]) == (0, 0, 0)


def test_drag_usb_never_lifts_tip_mid_gesture(probe):
    replies, _, reports, _, _, _ = run_scenario(probe, "drag_usb")
    assert "1 ok" in replies
    frames = _touch_frames(reports)
    assert len(frames) >= 4
    assert frames[0]["tip0"] == 1 and frames[0]["x0"] == 4000 and frames[0]["y0"] == 10000
    for frame in frames[1:-1]:
        assert frame["tip0"] == 1
    xs = [f["x0"] for f in frames[:-1]]
    assert xs == sorted(xs)
    assert frames[-2]["x0"] == 24000 and frames[-2]["y0"] == 10000
    assert frames[-1]["tip0"] == 0


def test_pinch_and_drag_rejected_on_ble_rel_without_reports(probe):
    replies, _, reports, _, _, _ = run_scenario(probe, "rel_pinch_drag_rejected")
    assert replies == [
        "ok hello",
        "1 err absolute commands require absolute mode",
        "2 err absolute commands require absolute mode",
    ]
    assert _touch_frames(reports) == []


def test_overlong_request_fails_with_id_and_runs_no_hid(probe):
    replies, typed, reports, keypresses, release_all, consumer_releases = run_scenario(probe, "overflow_with_id")
    assert replies == ["ok hello", "7 err line too long", "2 ok"]
    assert typed == b""
    assert reports == []
    assert keypresses == b""
    assert release_all == 0
    assert consumer_releases == 0


def test_overlong_request_without_id_fails_and_keeps_link(probe):
    replies, typed, reports, keypresses, release_all, consumer_releases = run_scenario(probe, "overflow_without_id")
    assert replies == ["ok hello", "err line too long", "2 ok"]
    assert typed == b""
    assert reports == []
    assert keypresses == b""
    assert release_all == 0
    assert consumer_releases == 0


def test_keyboard_commands_rejected_without_hid_output(probe):
    replies, typed, reports, keypresses, release_all, consumer_releases = run_scenario(probe, "keyboard_disabled")
    assert replies == [
        "ok hello",
        "1 err keyboard disabled",
        "2 err keyboard disabled",
        "3 ok",
    ]
    assert typed == b""
    assert reports == []
    assert keypresses == b""
    assert release_all == 0
    assert consumer_releases == 0


def test_malformed_in_mode_commands_return_usage_without_hid_output(probe):
    replies, typed, reports, keypresses, release_all, consumer_releases = run_scenario(probe, "malformed_in_mode")
    usage = "err usage: in_mode usb_abs|ble_abs|ble_rel POINTER_COMMAND"
    assert replies == [
        "ok hello",
        f"1 {usage}",
        f"2 {usage}",
        f"3 {usage}",
        "4 ok",
    ]
    assert typed == b""
    assert reports == []
    assert keypresses == b""
    assert release_all == 0
    assert consumer_releases == 0


def test_malformed_commands_reply_usage_and_touch_no_hid(probe):
    replies, typed, reports, keypresses, release_all, consumer_releases = run_scenario(probe, "malformed")
    assert replies == [
        "ok hello",
        "1 err usage: tap X Y",
        "2 err usage: tap X Y",
        "3 err usage: abs X Y",
        "4 err usage: hold X Y [ms]",
        "5 err usage: scroll V H",
        "6 err usage: move DX DY [step]",
        "7 ok",
    ]
    assert typed == b""
    assert reports == []
    assert keypresses == b""
    assert release_all == 0
    assert consumer_releases == 0


def test_request_line_at_512_bytes_executes_ping_without_overflow(probe):
    replies, typed, reports, keypresses, release_all, consumer_releases = run_scenario(probe, "boundary_512_ping")
    assert replies == ["ok hello", "1 ok", "2 ok"]
    assert typed == b""
    assert reports == []
    assert keypresses == b""
    assert release_all == 0
    assert consumer_releases == 0


def test_request_line_at_513_bytes_is_rejected(probe):
    replies, typed, reports, keypresses, release_all, consumer_releases = run_scenario(probe, "boundary_513_ping")
    assert replies == ["ok hello", "1 err line too long", "2 ok"]
    assert typed == b""
    assert reports == []
    assert keypresses == b""
    assert release_all == 0
    assert consumer_releases == 0


def test_sketch_gatt_ota_upgrade_releases_hid_blocks_input_and_commits_slot(probe):
    result = subprocess.run(
        [str(probe), "gatt_ota_happy_and_input_lock"], capture_output=True, check=True, timeout=30
    )
    lines = result.stdout.decode("utf-8").splitlines()
    gatt = [line[5:] for line in lines if line.startswith("gatt=")]
    assert "ctrl|ok hello" in gatt
    assert "ctrl|1 ok" in gatt
    assert any(item.startswith("ctrl|2 ok {") and '"slot":"app1"' in item for item in gatt)
    assert "ctrl|3 err ota in progress" in gatt
    assert "ota|ack 256" in gatt
    assert "ota|ack 512" in gatt
    assert 'ctrl|4 ok {"slot":"app1","reboot":true}' in gatt
    assert (
        "boot_slot=1 ota_open=0 written=512 restarts=1 mouse_events=press:1,release:1 last_buttons=0 sha_match=1 nvs_phone=aa:bb:cc:dd:ee:01"
        in lines
    )


def test_sketch_gatt_ota_abort_and_disconnect_preserve_boot_slot_and_restore_hid(probe):
    result = subprocess.run(
        [str(probe), "gatt_ota_disconnect_and_abort_unlock"], capture_output=True, check=True, timeout=30
    )
    lines = result.stdout.decode("utf-8").splitlines()
    gatt = [line[5:] for line in lines if line.startswith("gatt=")]
    assert "ctrl|2 ok" in gatt
    assert "ctrl|3 ok" in gatt
    assert any(item.startswith("ctrl|4 ok {") and '"slot":"app1"' in item for item in gatt)
    assert "ctrl|5 ok" in gatt
    assert any(item.startswith("ctrl|6 ok {") and '"slot":"app1"' in item for item in gatt)
    assert 'ctrl|7 ok {"slot":"app1","reboot":true}' in gatt
    assert "disc_slot=0 aborts=2 disc_open=0 final_slot=1" in lines


def test_sketch_gatt_ota_rejects_unencrypted_unauth_tcp_and_preserves_reboot_grace(probe):
    result = subprocess.run(
        [str(probe), "gatt_ota_auth_and_security_guards"], capture_output=True, check=True, timeout=30
    )
    lines = result.stdout.decode("utf-8").splitlines()
    gatt = [line[5:] for line in lines if line.startswith("gatt=")]
    replies = [bytes.fromhex(line[6:]).decode("utf-8") for line in lines if line.startswith("reply=")]
    assert gatt.count("ctrl|err auth") == 6
    assert "ctrl|ok hello" in gatt
    assert 'ctrl|7 ok {"slot":"app1","reboot":true}' in gatt
    assert "ctrl|8 err ota rebooting" in gatt
    assert "1 err ota requires ble" in replies
    assert "2 err ota requires ble" in replies
    assert "3 err ota requires ble" in replies
    assert "rejected_unenc=3 unenc_open=0 unauth_open=0 boot_slot=1 restarts=1" in lines


def test_sketch_boot_selftest_defers_confirmation_and_reports_rollback(probe):
    result = subprocess.run(
        [str(probe), "ota_boot_confirm_and_rollback_report"], capture_output=True, check=True, timeout=30
    )
    lines = result.stdout.decode("utf-8").splitlines()
    assert "confirm_before=0 confirm_after=1" in lines
    gatt = [line[5:] for line in lines if line.startswith("gatt=")]
    assert any(
        item.startswith("ctrl|1 ok ")
        and '"slot":"app0"' in item
        and '"rollback_detected":true' in item
        and '"last_invalid":"app1"' in item
        for item in gatt
    )


def run_usb_scenario(probe, scenario):
    result = subprocess.run([str(probe), scenario], capture_output=True, check=True, timeout=60)
    replies: list[str] = []
    reports: list[tuple[int, bytes]] = []
    extras: dict[str, int] = {}
    for line in result.stdout.decode("ascii").splitlines():
        key, _, value = line.partition("=")
        if key == "usbreply":
            replies.append(value)
        elif key == "usbreport":
            report_id, _, payload = value.partition(":")
            reports.append((int(report_id), bytes.fromhex(payload)))
        elif key in {"held", "held_wired", "held_unplug", "adv", "adv_ble_only", "adv_wired", "adv_unplug"}:
            extras[key] = int(value)
    return replies, reports, extras


def test_usb_cdc_requires_hello_and_reassembles_split_and_coalesced_frames(probe):
    replies, reports, extras = run_usb_scenario(probe, "usb_cdc_session_and_framing")
    assert replies[:3] == ["1 err auth", "ok hello", "2 ok"]
    status = next(item for item in replies if item.startswith("3 ok {"))
    assert '"mode":"usb_abs"' in status
    assert '"transport":"usb_cdc"' in status
    assert '"usb":"ok"' in status
    assert replies[4:] == ["4 ok", "5 ok", "6 err pointer path changed"]
    # `4` raw tap plus `5 in_mode usb_abs tap`: each tap is tip down then tip up on Report ID 10.
    assert [report_id for report_id, _ in reports] == [10, 10, 10, 10]
    assert reports[0][1][0] == 0x01
    assert reports[1][1][0] == 0x00
    assert reports[2][1][0] == 0x01
    assert reports[-1][1][0] == 0x00
    assert extras["held"] == 0


def test_usb_cdc_rejects_overlong_line_without_hid_reports(probe):
    replies, reports, _ = run_usb_scenario(probe, "usb_cdc_overlong_rejected")
    assert replies == ["ok hello", "7 err line too long", "8 ok"]
    assert reports == []


def test_usb_cdc_reset_interrupts_in_flight_gesture(probe):
    replies, reports, extras = run_usb_scenario(probe, "usb_cdc_reset_interrupts_gesture")
    # The reset is answered from inside the swipe wait loop, so it can precede
    # the aborted gesture's own reply.
    assert replies[0] == "ok hello"
    assert sorted(replies[1:]) == ["1 err gesture interrupted", "2 ok"]
    assert replies[-1] == "1 err gesture interrupted"
    assert extras["held"] == 0
    assert reports and reports[-1][1][0] == 0x00


def test_usb_cdc_answers_hello_sent_during_an_in_flight_gesture(probe):
    # Round 3 f0012: the in-gesture control path used to `continue` before
    # printing the reply, so a mid-gesture `hello` lost its `ok hello` and the
    # phone's handshake slot timed out. Release semantics must survive the fix.
    replies, reports, extras = run_usb_scenario(probe, "usb_cdc_hello_during_gesture")
    assert replies == ["ok hello", "ok hello", "1 err gesture interrupted"]
    assert extras["held"] == 0
    assert reports and reports[-1][1][0] == 0x00


def test_usb_cdc_unplug_releases_held_touch_and_drops_authentication(probe):
    replies, _, extras = run_usb_scenario(probe, "usb_cdc_detach_releases_and_deauths")
    assert replies == ["ok hello", "1 ok", "2 err auth"]
    assert extras["held_wired"] == 1
    assert extras["held_unplug"] == 0


def test_usb_cdc_answers_wake_commands_with_voice_unavailable(probe):
    # t0149 Round 3 真机缺陷：wake_list 曾在 CDC 通道被当作未知指令。wake 指令现在
    # 与 BLE 共用同一回答，无语音服务的镜像两个指令都必须回 `err voice unavailable`。
    replies, reports, _ = run_usb_scenario(probe, "usb_cdc_wake_commands")
    assert replies == [
        "ok hello",
        "1 err voice unavailable",
        "2 err voice unavailable",
        "3 ok",
    ]
    assert reports == []


def test_usb_cdc_keeps_ble_advertising_silent_while_wired_and_restores_it(probe):
    replies, reports, extras = run_usb_scenario(probe, "usb_cdc_adv_silence_and_restore")
    assert replies == []
    assert reports == []
    assert extras["adv_ble_only"] == 1
    assert extras["adv_wired"] == 0
    assert extras["adv_unplug"] == 1
