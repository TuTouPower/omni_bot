import sys
from pathlib import Path

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "scripts"))

import sync_firmware_asset as sfa


def test_missing_secrets_rejected(tmp_path):
    with pytest.raises(sfa.FirmwareAssetError, match="secrets.h"):
        sfa.read_hid_token(tmp_path / "secrets.h")


def test_empty_token_rejected(tmp_path):
    secrets = tmp_path / "secrets.h"
    secrets.write_text('#define HID_TOKEN ""\n', encoding="utf-8")
    with pytest.raises(sfa.FirmwareAssetError, match="空令牌"):
        sfa.read_hid_token(secrets)


def test_placeholder_token_rejected(tmp_path):
    secrets = tmp_path / "secrets.h"
    secrets.write_text('#define HID_TOKEN "GENERATE_A_RANDOM_TOKEN"\n', encoding="utf-8")
    with pytest.raises(sfa.FirmwareAssetError, match="占位"):
        sfa.read_hid_token(secrets)

    secrets.write_text('#define HID_TOKEN "YOUR_HID_TOKEN"\n', encoding="utf-8")
    with pytest.raises(sfa.FirmwareAssetError, match="占位"):
        sfa.read_hid_token(secrets)


def test_short_token_rejected_and_legal_token_accepted(tmp_path):
    secrets = tmp_path / "secrets.h"
    secrets.write_text('#define HID_TOKEN "abc123"\n', encoding="utf-8")
    with pytest.raises(sfa.FirmwareAssetError, match="过短"):
        sfa.read_hid_token(secrets)

    secrets.write_text('#define HID_TOKEN "test-token-value"\n', encoding="utf-8")
    assert sfa.read_hid_token(secrets) == "test-token-value"


def test_token_must_be_baked_into_image():
    with pytest.raises(sfa.FirmwareAssetError, match="未包含 HID_TOKEN"):
        sfa.ensure_token_baked(b"\x00" * 512, "test-token-value")

    sfa.ensure_token_baked(b"prefix-test-token-value-suffix", "test-token-value")


def test_sync_rejects_tokenless_image(tmp_path, monkeypatch):
    source = tmp_path / "app.bin"
    source.write_bytes(b"\xe9" + b"\x00" * 600)
    secrets = tmp_path / "secrets.h"
    secrets.write_text('#define HID_TOKEN "test-token-value"\n', encoding="utf-8")
    monkeypatch.setattr(sfa, "SECRETS_H", secrets)
    with pytest.raises(sfa.FirmwareAssetError, match="未包含 HID_TOKEN"):
        sfa.sync_asset(source=source, output=tmp_path / "out")
