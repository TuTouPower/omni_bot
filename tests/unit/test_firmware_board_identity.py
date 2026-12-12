"""Board identity host tests: BLE name derivation + advertising backoff (t0144).

The probe compiles board_identity.h, the same header ble_hid.h wires into
BLE advertising, so these assertions exercise production derivation code.
"""

import subprocess
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[2]
HEADER_DIR = ROOT / "src/firmware/hid_bridge"
PROBE = Path(__file__).with_name("board_identity_probe.cpp")
MAC_A = "24:6F:28:A1:B2:C3"
MAC_B = "24:6F:28:11:22:33"


@pytest.fixture(scope="module")
def probe(tmp_path_factory):
    binary = tmp_path_factory.mktemp("board_identity") / "probe"
    subprocess.run(
        [
            "g++",
            "-std=c++17",
            "-Wall",
            "-Wextra",
            "-Werror",
            "-I",
            str(HEADER_DIR),
            str(PROBE),
            "-o",
            str(binary),
        ],
        check=True,
        capture_output=True,
    )
    return binary


def run_probe(probe, *args):
    result = subprocess.run([str(probe), *args], capture_output=True, check=True, timeout=10)
    return result.stdout.decode("ascii")


def test_name_uses_last_three_mac_bytes_uppercase(probe):
    assert run_probe(probe, "name", MAC_A) == "AI Fei-A1B2C3"
    assert run_probe(probe, "name", MAC_B) == "AI Fei-112233"
    assert run_probe(probe, "name", MAC_A.lower()) == "AI Fei-A1B2C3"
    assert run_probe(probe, "name", "246F28A1B2C3") == "AI Fei-A1B2C3"
    assert run_probe(probe, "name_bytes", "36", "111", "40", "161", "178", "195") == "AI Fei-A1B2C3"


def test_name_fallback_is_deterministic(probe):
    for bad in ("", "00:00:00:00:00:00", "not-a-mac", "24:6F:28:A1:B2", "24:6F:28:A1:B2:C3:DD", "GG:6F:28:A1:B2:C3"):
        assert run_probe(probe, "name", bad) == "AI Fei-000000", bad
    assert run_probe(probe, "name_bytes", "0", "0", "0", "0", "0", "0") == "AI Fei-000000"
    name, _backoff = run_probe(probe, "fallback").rsplit(" ", 1)
    assert name == "AI Fei-000000"


def test_backoff_bounded_reproducible_and_mac_dependent(probe):
    for mac in (MAC_A, MAC_B, "00:00:00:00:00:00", "FF:FF:FF:FF:FF:FF"):
        first = int(run_probe(probe, "backoff", mac))
        second = int(run_probe(probe, "backoff", mac))
        assert first == second
        assert 0 <= first <= 600
    assert run_probe(probe, "backoff", MAC_A) != run_probe(probe, "backoff", MAC_B)
    fallback_backoff = run_probe(probe, "fallback").rsplit(" ", 1)[1]
    assert fallback_backoff == run_probe(probe, "backoff", "00:00:00:00:00:00")
    assert fallback_backoff == run_probe(probe, "backoff_bytes", "0", "0", "0", "0", "0", "0")


def test_name_keeps_ai_fei_prefix_for_scan_filters(probe):
    # Phone-side scan filters match the "AI Fei" prefix; full name is 13 chars.
    name = run_probe(probe, "name", MAC_A)
    assert name.startswith("AI Fei-")
    assert len(name) == 13


def test_status_json_reuses_broadcast_name_source():
    """statusJson 的 board_id 必须复用 BleHid 已派生广播名，禁止重读 MAC 双源。"""
    ino = (HEADER_DIR / "hid_bridge.ino").read_text(encoding="utf-8")
    header = (HEADER_DIR / "ble_hid.h").read_text(encoding="utf-8")
    assert "deviceName()" in header
    assert "bleHid.deviceName()" in ino
    assert '\\"board_id\\"' in ino
    # ino 内不再直接 esp_read_mac 派生板号（双源分叉）。
    status_region = ino[ino.index("String statusJson()"):]
    assert "esp_read_mac" not in status_region.split("bool waitWhileControlling")[0]
