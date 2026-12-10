#!/usr/bin/env python3
"""同步 ESP32-S3 合一固件应用镜像到 APK 内置资产并生成版本/SHA-256 清单。

`./src/firmware/build.sh` 产出的 `hid_bridge.ino.bin` 是可直接写入 `app0`/`app1`
的应用镜像。脚本校验 ESP32-S3 镜像头、提取固件内嵌语义版本号，复制为
`assets/firmware/firmware.bin` 并写入 `manifest.json`。`--check` 供 Gradle
打包门禁复核内置资产，缺失、篡改或清单不符时以非零退出码阻断 APK 产出。
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import struct
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_SOURCE = ROOT / "src" / "firmware" / "hid_bridge" / "build" / "unified" / "hid_bridge.ino.bin"
DEFAULT_OUTPUT = ROOT / "src" / "app" / "src" / "standalone" / "assets" / "firmware"

MANIFEST_SCHEMA = 1
MANIFEST_FILE = "manifest.json"
FIRMWARE_FILE = "firmware.bin"
CHIP_NAME = "esp32-s3"
CHIP_ID = 0x0009
MIN_IMAGE_BYTES = 288
MAX_IMAGE_BYTES = 3 * 1024 * 1024
# Single app-slot capacities per partition table (partitions.csv / partitions_4m.csv).
FLASH_SLOT_BYTES = {"4M": 0x1F0000, "16M": MAX_IMAGE_BYTES}
ESP_IMAGE_MAGIC = 0xE9
ESP_APP_DESC_OFFSET = 32
ESP_APP_DESC_MAGIC = 0xABCD5432
VERSION_PATTERN = re.compile(r"AIOU_FW_META:ver=([0-9]+\.[0-9]+\.[0-9]+(?:[-+][0-9A-Za-z.-]+)?);")
SEMANTIC_VERSION = re.compile(r"^[0-9]+\.[0-9]+\.[0-9]+(?:[-+][0-9A-Za-z.-]+)?$")
SHA256_PATTERN = re.compile(r"^[0-9a-f]{64}$")
BUILD_GUIDANCE = (
    "请先运行 ./src/firmware/build.sh 编译最新合一固件，"
    "再运行 python3 scripts/sync_firmware_asset.py 生成内置资产"
)
SECRETS_H = ROOT / "src" / "firmware" / "hid_bridge" / "secrets.h"
HID_TOKEN_PATTERN = re.compile(r'#define\s+HID_TOKEN\s+"([^"]*)"')
MIN_HID_TOKEN_LENGTH = 16
PLACEHOLDER_HID_TOKENS = {
    "GENERATE_A_RANDOM_TOKEN",
    "YOUR_HID_TOKEN",
    "YOUR_TOKEN",
    "CHANGE_ME",
    "CHANGEME",
    "EXAMPLE_TOKEN",
    "REPLACE_ME",
}


def read_hid_token(secrets_path: Path | None = None) -> str:
    """读取本地 secrets.h 中的 HID_TOKEN（仅返回长度校验结果，不打印内容）。"""
    if secrets_path is None:
        secrets_path = SECRETS_H
    if not secrets_path.is_file():
        raise FirmwareAssetError(
            f"缺少 {secrets_path}：内置固件必须带真实令牌构建，否则设备鉴权必然失败；"
            "请从主仓复制该文件（已 gitignore，禁止入库）后重新构建"
        )
    match = HID_TOKEN_PATTERN.search(secrets_path.read_text(encoding="utf-8", errors="ignore"))
    token = match.group(1) if match else ""
    if not token:
        raise FirmwareAssetError(
            "secrets.h 未定义非空 HID_TOKEN：空令牌镜像会让已配对手机鉴权失败，禁止同步为内置资产"
        )
    if token.upper() in PLACEHOLDER_HID_TOKENS or token.upper().startswith("YOUR_"):
        raise FirmwareAssetError(
            "secrets.h 的 HID_TOKEN 是示例占位值：请生成随机令牌写入本地 secrets.h，禁止同步为内置资产"
        )
    if len(token) < MIN_HID_TOKEN_LENGTH:
        raise FirmwareAssetError(
            f"secrets.h 的 HID_TOKEN 过短（{len(token)} 字符）：请使用至少 {MIN_HID_TOKEN_LENGTH} 字符的随机令牌"
        )
    return token


def ensure_token_baked(data: bytes, token: str) -> None:
    if token.encode("utf-8") not in data:
        raise FirmwareAssetError("固件镜像未包含 HID_TOKEN：该镜像构建时未带 secrets.h，禁止同步为内置资产")


class FirmwareAssetError(ValueError):
    """内置固件资产缺失、损坏或与清单不一致。"""


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def validate_app_image(
    data: bytes, label: str = "固件应用镜像", max_image_bytes: int = MAX_IMAGE_BYTES
) -> None:
    if len(data) < MIN_IMAGE_BYTES:
        raise FirmwareAssetError(f"{label}体积过小（{len(data)} 字节），不是合法 ESP32-S3 应用镜像")
    if len(data) > max_image_bytes:
        raise FirmwareAssetError(f"{label}超过 OTA 分区上限（{len(data)} 字节，最大 {max_image_bytes}）")
    if data[0] != ESP_IMAGE_MAGIC:
        raise FirmwareAssetError(f"{label}镜像头魔数非法，仅支持 ESP32-S3 应用二进制（.ino.bin）")
    if not 1 <= data[1] <= 16:
        raise FirmwareAssetError(f"{label}段数量异常（{data[1]}）")
    chip_id = struct.unpack_from("<H", data, 12)[0]
    if chip_id != CHIP_ID:
        raise FirmwareAssetError(f"{label}目标芯片不匹配（chip_id=0x{chip_id:04x}），仅支持 ESP32-S3")
    app_desc_magic = struct.unpack_from("<I", data, ESP_APP_DESC_OFFSET)[0]
    if app_desc_magic != ESP_APP_DESC_MAGIC:
        raise FirmwareAssetError(f"{label}缺少 ESP-IDF 应用描述头，请勿使用 merged 或 bootloader 镜像")


def extract_version(data: bytes) -> str:
    text = data.decode("latin-1")
    match = VERSION_PATTERN.search(text)
    if match is None:
        raise FirmwareAssetError("固件镜像缺少 AIOU_FW_META 语义版本元数据，无法生成内置固件清单")
    version = match.group(1)
    if not SEMANTIC_VERSION.fullmatch(version):
        raise FirmwareAssetError(f"固件内嵌版本号不是语义版本：{version}")
    return version


def build_manifest(data: bytes, max_image_bytes: int = MAX_IMAGE_BYTES) -> dict:
    validate_app_image(data, max_image_bytes=max_image_bytes)
    version = extract_version(data)
    return {
        "schema": MANIFEST_SCHEMA,
        "version": version,
        "chip": CHIP_NAME,
        "chipId": CHIP_ID,
        "fileName": FIRMWARE_FILE,
        "sizeBytes": len(data),
        "sha256": sha256_bytes(data),
    }


def atomic_write(path: Path, data: bytes) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_suffix(path.suffix + ".tmp")
    temporary.write_bytes(data)
    temporary.replace(path)


def sync_asset(
    source: Path = DEFAULT_SOURCE,
    output: Path = DEFAULT_OUTPUT,
    max_image_bytes: int = MAX_IMAGE_BYTES,
) -> dict:
    if not source.is_file():
        raise FirmwareAssetError(f"缺少合一固件应用镜像：{source}；{BUILD_GUIDANCE}")
    data = source.read_bytes()
    ensure_token_baked(data, read_hid_token())
    manifest = build_manifest(data, max_image_bytes=max_image_bytes)
    atomic_write(output / FIRMWARE_FILE, data)
    atomic_write(
        output / MANIFEST_FILE,
        (json.dumps(manifest, ensure_ascii=False, indent=2, sort_keys=True) + "\n").encode("utf-8"),
    )
    return manifest


def _read_manifest(output: Path) -> dict:
    manifest_path = output / MANIFEST_FILE
    if not manifest_path.is_file():
        raise FirmwareAssetError(f"缺少内置固件清单：{manifest_path}；{BUILD_GUIDANCE}")
    try:
        manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as error:
        raise FirmwareAssetError(f"内置固件清单无法解析：{manifest_path}（{error}）；{BUILD_GUIDANCE}") from error
    if not isinstance(manifest, dict):
        raise FirmwareAssetError(f"内置固件清单格式非法：{manifest_path}；{BUILD_GUIDANCE}")
    if manifest.get("schema") != MANIFEST_SCHEMA:
        raise FirmwareAssetError(f"内置固件清单 schema 不受支持：{manifest.get('schema')}；{BUILD_GUIDANCE}")
    version = manifest.get("version")
    if not isinstance(version, str) or not SEMANTIC_VERSION.fullmatch(version):
        raise FirmwareAssetError(f"内置固件清单版本号非法：{version}；{BUILD_GUIDANCE}")
    if manifest.get("chip") != CHIP_NAME or manifest.get("chipId") != CHIP_ID:
        raise FirmwareAssetError(f"内置固件清单目标芯片不是 ESP32-S3；{BUILD_GUIDANCE}")
    if manifest.get("fileName") != FIRMWARE_FILE:
        raise FirmwareAssetError(f"内置固件清单文件名必须是 {FIRMWARE_FILE}；{BUILD_GUIDANCE}")
    size = manifest.get("sizeBytes")
    if not isinstance(size, int) or isinstance(size, bool) or size < MIN_IMAGE_BYTES:
        raise FirmwareAssetError(f"内置固件清单体积非法：{size}；{BUILD_GUIDANCE}")
    sha256 = manifest.get("sha256")
    if not isinstance(sha256, str) or not SHA256_PATTERN.fullmatch(sha256.lower()):
        raise FirmwareAssetError(f"内置固件清单 SHA-256 非法：{sha256}；{BUILD_GUIDANCE}")
    return manifest


def check_asset(
    output: Path = DEFAULT_OUTPUT, max_image_bytes: int = MAX_IMAGE_BYTES
) -> dict:
    manifest = _read_manifest(output)
    image_path = output / manifest["fileName"]
    if not image_path.is_file():
        raise FirmwareAssetError(f"缺少内置固件镜像：{image_path}；{BUILD_GUIDANCE}")
    data = image_path.read_bytes()
    ensure_token_baked(data, read_hid_token())
    validate_app_image(data, "内置固件", max_image_bytes=max_image_bytes)
    if len(data) != manifest["sizeBytes"]:
        raise FirmwareAssetError(
            f"内置固件体积与清单不一致（实际 {len(data)}，清单 {manifest['sizeBytes']}）；{BUILD_GUIDANCE}"
        )
    actual_sha = sha256_bytes(data)
    if actual_sha.lower() != manifest["sha256"].lower():
        raise FirmwareAssetError(
            f"内置固件 SHA-256 与清单不一致（实际 {actual_sha}，清单 {manifest['sha256']}）；{BUILD_GUIDANCE}"
        )
    embedded_version = extract_version(data)
    if embedded_version != manifest["version"]:
        raise FirmwareAssetError(
            f"内置固件内嵌版本 {embedded_version} 与清单 {manifest['version']} 不一致；{BUILD_GUIDANCE}"
        )
    if build_manifest(data, max_image_bytes=max_image_bytes) != manifest:
        raise FirmwareAssetError(f"内置固件清单字段与镜像头不一致；{BUILD_GUIDANCE}")
    return manifest


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="只校验内置资产，不复制固件")
    parser.add_argument("--source", type=Path, default=DEFAULT_SOURCE, help="合一固件应用镜像路径")
    parser.add_argument("--output", type=Path, default=DEFAULT_OUTPUT, help="APK 内置固件资产目录")
    parser.add_argument(
        "--flash-size",
        choices=sorted(FLASH_SLOT_BYTES),
        default="16M",
        help="按分区表单槽上限校验镜像体积：16M=3MiB（默认），4M=0x1F0000（partitions_4m.csv）",
    )
    args = parser.parse_args()
    max_image_bytes = FLASH_SLOT_BYTES[args.flash_size]
    try:
        manifest = (
            check_asset(args.output, max_image_bytes=max_image_bytes)
            if args.check
            else sync_asset(args.source, args.output, max_image_bytes=max_image_bytes)
        )
    except (OSError, FirmwareAssetError) as error:
        print(f"内置固件资产校验失败：{error}", file=sys.stderr)
        return 2
    action = "校验通过" if args.check else "已生成"
    print(f"内置固件{action}：v{manifest['version']} ｜ {manifest['sizeBytes']} 字节 ｜ SHA-256 {manifest['sha256']}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
