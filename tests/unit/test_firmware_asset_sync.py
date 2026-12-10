"""内置配套固件资产同步、校验与 APK 打包门禁的单元测试。"""

import importlib.util
import json
import struct
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[2]
SCRIPT = ROOT / "scripts" / "sync_firmware_asset.py"


def load_script():
    spec = importlib.util.spec_from_file_location("sync_firmware_asset", SCRIPT)
    module = importlib.util.module_from_spec(spec)
    assert spec.loader is not None
    spec.loader.exec_module(module)
    return module


def make_esp32s3_image(
    size: int = 1024,
    *,
    version: str = "0.5.0",
    magic: int = 0xE9,
    segments: int = 4,
    chip_id: int = 0x0009,
    app_desc_magic: int = 0xABCD5432,
    token: bytes = b"test-token-value",
) -> bytes:
    buf = bytearray(b"\x5a" * size)
    buf[0] = magic
    buf[1] = segments
    struct.pack_into("<H", buf, 12, chip_id)
    struct.pack_into("<I", buf, 32, app_desc_magic)
    meta = f"OBOT_FW_META:ver={version};".encode("utf-8")
    buf[160 : 160 + len(meta)] = meta
    buf[320 : 320 + len(token)] = token
    return bytes(buf)


def install_test_secrets(module, tmp_path, token: str = "test-token-value"):
    """同步/校验门禁要求镜像内嵌 HID_TOKEN：为假镜像注入测试令牌的 secrets.h。"""
    secrets = tmp_path / "secrets.h"
    secrets.write_text(f'#define HID_TOKEN "{token}"\n', encoding="utf-8")
    module.SECRETS_H = secrets


def write_output_bypassing_token_gate(module, tmp_path, image: bytes):
    """绕过同步令牌门禁直接落盘资产，供 --check 三态门禁集成断言初始态。"""
    output = tmp_path / "firmware"
    manifest = module.build_manifest(image)
    module.atomic_write(output / module.FIRMWARE_FILE, image)
    module.atomic_write(
        output / module.MANIFEST_FILE,
        (json.dumps(manifest, ensure_ascii=False, indent=2, sort_keys=True) + "\n").encode("utf-8"),
    )
    return output


def test_sync_writes_firmware_and_manifest_with_version_size_and_sha(tmp_path):
    module = load_script()
    install_test_secrets(module, tmp_path)
    image = make_esp32s3_image(version="0.5.0")
    source = tmp_path / "hid_bridge.ino.bin"
    source.write_bytes(image)
    output = tmp_path / "assets" / "firmware"

    manifest = module.sync_asset(source=source, output=output)

    assert (output / "firmware.bin").read_bytes() == image
    stored = json.loads((output / "manifest.json").read_text(encoding="utf-8"))
    assert stored == manifest
    assert manifest["schema"] == 1
    assert manifest["version"] == "0.5.0"
    assert manifest["chip"] == "esp32-s3"
    assert manifest["chipId"] == 0x0009
    assert manifest["fileName"] == "firmware.bin"
    assert manifest["sizeBytes"] == len(image)
    assert manifest["sha256"] == module.sha256_bytes(image)
    assert module.check_asset(output=output) == manifest


def test_check_asset_token_gate_three_states(tmp_path):
    module = load_script()

    # 合法令牌：check 通过。
    install_test_secrets(module, tmp_path)
    legal_output = write_output_bypassing_token_gate(
        module, tmp_path / "legal", make_esp32s3_image(version="0.5.0")
    )
    assert module.check_asset(output=legal_output)["version"] == "0.5.0"

    # 示例占位令牌：镜像内嵌占位串也必须在 check 阶段拒绝。
    install_test_secrets(module, tmp_path, token="GENERATE_A_RANDOM_TOKEN")
    placeholder_output = write_output_bypassing_token_gate(
        module,
        tmp_path / "placeholder",
        make_esp32s3_image(version="0.5.0", token=b"GENERATE_A_RANDOM_TOKEN"),
    )
    with pytest.raises(module.FirmwareAssetError, match="占位"):
        module.check_asset(output=placeholder_output)

    # 缺失令牌：secrets.h 不存在时 check 拒绝。
    module.SECRETS_H = tmp_path / "absent" / "secrets.h"
    with pytest.raises(module.FirmwareAssetError, match="secrets.h"):
        module.check_asset(output=legal_output)


def test_extract_version_and_manifest_preserve_build_suffix(tmp_path):
    module = load_script()
    install_test_secrets(module, tmp_path)
    image = make_esp32s3_image(version="0.5.0+build7")
    # 与 Kotlin 侧同一输入同一结果：保留 +build 后缀而非截断。
    assert module.extract_version(image) == "0.5.0+build7"
    assert module.build_manifest(image)["version"] == "0.5.0+build7"

    source = tmp_path / "hid_bridge.ino.bin"
    source.write_bytes(image)
    output = tmp_path / "firmware"
    manifest = module.sync_asset(source=source, output=output)
    assert manifest["version"] == "0.5.0+build7"
    assert module.check_asset(output=output)["version"] == "0.5.0+build7"


def test_validate_rejects_bad_header_missing_version_and_semantic_version(tmp_path):
    module = load_script()
    for label, image in {
        "magic": make_esp32s3_image(magic=0x00),
        "chip": make_esp32s3_image(chip_id=0x0000),
        "app_desc": make_esp32s3_image(app_desc_magic=0x12345678),
        "segments": make_esp32s3_image(segments=0),
        "too_small": b"\xe9" + b"\x00" * 8,
    }.items():
        with pytest.raises(module.FirmwareAssetError):
            module.validate_app_image(image, label)

    no_version = bytearray(make_esp32s3_image())
    no_version[160:200] = b"\x00" * 40
    with pytest.raises(module.FirmwareAssetError):
        module.extract_version(bytes(no_version))

    with pytest.raises(module.FirmwareAssetError):
        module.extract_version(make_esp32s3_image(version="latest"))


def test_sync_fails_when_source_missing(tmp_path):
    module = load_script()
    with pytest.raises(module.FirmwareAssetError) as error:
        module.sync_asset(source=tmp_path / "missing.bin", output=tmp_path / "firmware")
    assert "build.sh" in str(error.value)


def test_check_asset_detects_missing_tampered_image_and_manifest_mismatch(tmp_path):
    module = load_script()
    install_test_secrets(module, tmp_path)
    source = tmp_path / "hid_bridge.ino.bin"
    source.write_bytes(make_esp32s3_image(version="0.5.0"))
    output = tmp_path / "firmware"
    module.sync_asset(source=source, output=output)

    with pytest.raises(module.FirmwareAssetError):
        module.check_asset(output=tmp_path / "absent")

    tampered = bytearray((output / "firmware.bin").read_bytes())
    tampered[-1] ^= 0xFF
    (output / "firmware.bin").write_bytes(bytes(tampered))
    with pytest.raises(module.FirmwareAssetError) as error:
        module.check_asset(output=output)
    assert "SHA-256" in str(error.value)

    module.sync_asset(source=source, output=output)
    manifest = json.loads((output / "manifest.json").read_text(encoding="utf-8"))
    manifest["version"] = "0.6.0"
    (output / "manifest.json").write_text(json.dumps(manifest), encoding="utf-8")
    with pytest.raises(module.FirmwareAssetError):
        module.check_asset(output=output)


def test_generic_4m_slot_capacity_bounds_image(tmp_path):
    module = load_script()
    slot = module.FLASH_SLOT_BYTES["4M"]
    assert slot == 0x1F0000
    # Exactly slot-sized image passes; one byte over is rejected for 4M
    # but still passes the default 16M (3 MiB) bound.
    fits = make_esp32s3_image(size=slot)
    module.validate_app_image(fits, max_image_bytes=slot)
    oversized = make_esp32s3_image(size=slot + 1)
    module.validate_app_image(oversized)
    with pytest.raises(module.FirmwareAssetError, match="超过 OTA 分区上限"):
        module.validate_app_image(oversized, max_image_bytes=slot)
    with pytest.raises(module.FirmwareAssetError, match="超过 OTA 分区上限"):
        module.build_manifest(oversized, max_image_bytes=slot)


def test_sync_and_check_with_generic_4m_capacity(tmp_path):
    module = load_script()
    install_test_secrets(module, tmp_path)
    source = tmp_path / "hid_bridge.ino.bin"
    source.write_bytes(make_esp32s3_image(version="0.5.0"))
    output = tmp_path / "firmware"
    manifest = module.sync_asset(
        source=source, output=output, max_image_bytes=module.FLASH_SLOT_BYTES["4M"]
    )
    assert module.check_asset(
        output=output, max_image_bytes=module.FLASH_SLOT_BYTES["4M"]
    ) == manifest


def test_default_output_matches_gradle_standalone_firmware_dir():
    """默认输出须与 Gradle verifyStandaloneBundledFirmware 校验目录一致（t0159）。"""
    import inspect
    import re

    module = load_script()
    gradle = (ROOT / "src" / "app" / "build.gradle.kts").read_text(encoding="utf-8")
    match = re.search(r'val standaloneFirmwareDir = layout\.projectDirectory\.dir\("([^"]+)"\)', gradle)
    assert match, "build.gradle.kts 未声明 standaloneFirmwareDir"
    expected = ROOT / "src" / "app" / match.group(1)
    assert module.DEFAULT_OUTPUT == expected
    assert "src/main/assets" not in str(module.DEFAULT_OUTPUT)
    assert inspect.signature(module.check_asset).parameters["output"].default == expected
    assert inspect.signature(module.sync_asset).parameters["output"].default == expected


def test_check_asset_rejects_manifest_that_disagrees_with_header(tmp_path):
    module = load_script()
    install_test_secrets(module, tmp_path)
    source = tmp_path / "hid_bridge.ino.bin"
    source.write_bytes(make_esp32s3_image(version="0.5.0"))
    output = tmp_path / "firmware"
    module.sync_asset(source=source, output=output)

    manifest = json.loads((output / "manifest.json").read_text(encoding="utf-8"))
    manifest["chip"] = "esp32"
    (output / "manifest.json").write_text(json.dumps(manifest), encoding="utf-8")
    with pytest.raises(module.FirmwareAssetError):
        module.check_asset(output=output)
