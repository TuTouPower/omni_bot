#!/usr/bin/env python3
"""standalone APK 结构门禁（t0182 删除 bridge 变体后只剩 standalone）。

在 Gradle 打包后检查真实产物，而不是只看源码目录：
保留离线 ASR tokens 与 JNI（模型本体 t0176 起运行时下载、不打包）、
16M 带麦固件，并保留麦克风权限与 `specialUse|microphone` 前台服务类型。
"""
from __future__ import annotations

import argparse
import hashlib
import json
import sys
import xml.etree.ElementTree as ET
import zipfile
from dataclasses import dataclass, field
from pathlib import Path

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"
FLASH_16M_SLOT_BYTES = 3 * 1024 * 1024
RECORD_AUDIO = "android.permission.RECORD_AUDIO"
FOREGROUND_SERVICE_MICROPHONE = "android.permission.FOREGROUND_SERVICE_MICROPHONE"
READ_MEDIA_IMAGES = "android.permission.READ_MEDIA_IMAGES"
READ_MEDIA_VIDEO = "android.permission.READ_MEDIA_VIDEO"
READ_MEDIA_AUDIO = "android.permission.READ_MEDIA_AUDIO"
READ_MEDIA_VISUAL_USER_SELECTED = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"
READ_EXTERNAL_STORAGE = "android.permission.READ_EXTERNAL_STORAGE"
MANAGE_EXTERNAL_STORAGE = "android.permission.MANAGE_EXTERNAL_STORAGE"
WRITE_EXTERNAL_STORAGE = "android.permission.WRITE_EXTERNAL_STORAGE"
READ_CONTACTS = "android.permission.READ_CONTACTS"
READ_SMS = "android.permission.READ_SMS"
CALL_PHONE = "android.permission.CALL_PHONE"
ACCESS_FINE_LOCATION = "android.permission.ACCESS_FINE_LOCATION"
ACCESS_COARSE_LOCATION = "android.permission.ACCESS_COARSE_LOCATION"
LEGACY_BLUETOOTH = "android.permission.BLUETOOTH"
LEGACY_BLUETOOTH_ADMIN = "android.permission.BLUETOOTH_ADMIN"
MODERN_BLUETOOTH_SCAN = "android.permission.BLUETOOTH_SCAN"
MODERN_BLUETOOTH_CONNECT = "android.permission.BLUETOOTH_CONNECT"
STANDALONE_JNI_FILES = (
    "lib/arm64-v8a/libonnxruntime.so",
    "lib/arm64-v8a/libsherpa-onnx-jni.so",
    "lib/arm64-v8a/libsherpa-onnx-c-api.so",
    "lib/arm64-v8a/libsherpa-onnx-cxx-api.so",
)
FIRMWARE_BIN = "assets/firmware/firmware.bin"
FIRMWARE_MANIFEST = "assets/firmware/manifest.json"
ASR_REQUIRED_FILES = (
    "assets/asr/tokens.txt",
)
ASR_MODEL_FILE = "assets/asr/model.int8.onnx"


@dataclass
class CheckReport:
    edition: str
    apk: str
    checks: list[str] = field(default_factory=list)
    failures: list[str] = field(default_factory=list)

    def add(self, label: str, ok: bool, detail: str = "") -> None:
        line = f"{'PASS' if ok else 'FAIL'} {label}" + (f"：{detail}" if detail else "")
        (self.checks if ok else self.failures).append(line)

    @property
    def ok(self) -> bool:
        return not self.failures


def permissions_from_manifest(manifest_text: str) -> set[str]:
    root = ET.fromstring(manifest_text)
    return {
        element.get(f"{ANDROID_NS}name", "")
        for element in root.findall("uses-permission")
    }


def max_sdk_versions(manifest_text: str) -> dict[str, str]:
    root = ET.fromstring(manifest_text)
    return {
        element.get(f"{ANDROID_NS}name", ""): element.get(f"{ANDROID_NS}maxSdkVersion", "")
        for element in root.findall("uses-permission")
    }


def bluetooth_permission_checks(report: CheckReport, manifest_text: str) -> None:
    """minSdk=30 双栈：API 30 需 legacy 蓝牙权限，API 31+ 需 BLUETOOTH_SCAN/CONNECT。"""
    bounded = max_sdk_versions(manifest_text)
    legacy = {
        name: bounded.get(name)
        for name in (LEGACY_BLUETOOTH, LEGACY_BLUETOOTH_ADMIN)
    }
    report.add(
        "Manifest 声明 Android 11 legacy BLUETOOTH/BLUETOOTH_ADMIN 且 maxSdkVersion=30",
        all(value == "30" for value in legacy.values()),
        " / ".join(f"{name.split('.')[-1]}={value!r}" for name, value in legacy.items()),
    )
    permissions = permissions_from_manifest(manifest_text)
    report.add(
        "Manifest 声明 Android 12+ BLUETOOTH_SCAN/BLUETOOTH_CONNECT",
        {MODERN_BLUETOOTH_SCAN, MODERN_BLUETOOTH_CONNECT}.issubset(permissions),
    )


def foreground_service_types(manifest_text: str, service_name: str) -> set[str]:
    root = ET.fromstring(manifest_text)
    for service in root.findall(".//service"):
        if service.get(f"{ANDROID_NS}name", "") == service_name:
            raw = service.get(f"{ANDROID_NS}foregroundServiceType", "")
            return {part.strip() for part in raw.split("|") if part.strip()}
    return set()


def firmware_checks(report: CheckReport, entries: dict[str, bytes], slot_limit: int) -> None:
    manifest_raw = entries.get(FIRMWARE_MANIFEST)
    binary = entries.get(FIRMWARE_BIN)
    report.add("内置固件清单存在", manifest_raw is not None, FIRMWARE_MANIFEST)
    report.add("内置固件镜像存在", binary is not None, FIRMWARE_BIN)
    if manifest_raw is None or binary is None:
        return
    try:
        manifest = json.loads(manifest_raw.decode("utf-8"))
    except (UnicodeDecodeError, json.JSONDecodeError) as error:
        report.add("内置固件清单可解析", False, str(error))
        return
    report.add("内置固件清单可解析", True)
    report.add(
        "内置固件符合单槽上限",
        len(binary) <= slot_limit,
        f"{len(binary)} <= {slot_limit} 字节",
    )
    report.add(
        "内置固件字节数与清单一致",
        manifest.get("sizeBytes") == len(binary),
        f"清单 {manifest.get('sizeBytes')} / 实际 {len(binary)}",
    )
    report.add(
        "内置固件 SHA-256 与清单一致",
        str(manifest.get("sha256", "")).lower() == hashlib.sha256(binary).hexdigest(),
    )


def evaluate_standalone(
    entries: dict[str, bytes],
    apk_size: int,
    manifest_text: str,
) -> CheckReport:
    report = CheckReport("standalone", "")
    missing_asr = [name for name in ASR_REQUIRED_FILES if name not in entries]
    report.add("保留离线 ASR tokens", not missing_asr, ", ".join(missing_asr))
    report.add(
        "ASR 模型不打包（运行时下载）",
        ASR_MODEL_FILE not in entries,
        ASR_MODEL_FILE,
    )
    report.add("APK 体积 ≤60MiB", apk_size <= 60 * 1024 * 1024, f"{apk_size} bytes")
    missing_jni = [name for name in STANDALONE_JNI_FILES if name not in entries]
    report.add("保留 sherpa-onnx / onnxruntime JNI", not missing_jni, ", ".join(missing_jni))
    firmware_checks(report, entries, FLASH_16M_SLOT_BYTES)
    permissions = permissions_from_manifest(manifest_text)
    report.add("Manifest 保留 RECORD_AUDIO", RECORD_AUDIO in permissions)
    report.add(
        "Manifest 保留 FOREGROUND_SERVICE_MICROPHONE",
        FOREGROUND_SERVICE_MICROPHONE in permissions,
    )
    report.add(
        "Manifest 声明 READ_MEDIA_IMAGES/VIDEO/AUDIO 与部分照片授权",
        {READ_MEDIA_IMAGES, READ_MEDIA_VIDEO, READ_MEDIA_AUDIO, READ_MEDIA_VISUAL_USER_SELECTED}
        .issubset(permissions),
    )
    report.add(
        "Manifest 声明 READ_EXTERNAL_STORAGE 且 maxSdkVersion=32",
        max_sdk_versions(manifest_text).get(READ_EXTERNAL_STORAGE) == "32",
    )
    report.add(
        "Manifest 声明 MANAGE_EXTERNAL_STORAGE 与 READ_CONTACTS/READ_SMS",
        {MANAGE_EXTERNAL_STORAGE, READ_CONTACTS, READ_SMS}.issubset(permissions),
    )
    report.add(
        "Manifest 声明 WRITE_EXTERNAL_STORAGE 且 maxSdkVersion=29",
        max_sdk_versions(manifest_text).get(WRITE_EXTERNAL_STORAGE) == "29",
    )
    report.add(
        "Manifest 声明 CALL_PHONE",
        CALL_PHONE in permissions,
    )
    report.add(
        "Manifest 声明 CAMERA",
        "android.permission.CAMERA" in permissions,
    )
    scan_flags = ""
    for element in ET.fromstring(manifest_text).findall("uses-permission"):
        if element.get(f"{ANDROID_NS}name") == MODERN_BLUETOOTH_SCAN:
            scan_flags = element.get(f"{ANDROID_NS}usesPermissionFlags", "")
    report.add(
        "Manifest BLUETOOTH_SCAN 声明 neverForLocation",
        scan_flags == "neverForLocation",
        scan_flags or "缺失",
    )
    bounded_locations = max_sdk_versions(manifest_text)
    report.add(
        "Manifest 定位权限不再限版本（无 maxSdkVersion）",
        bounded_locations.get(ACCESS_FINE_LOCATION, "") == "" and
        bounded_locations.get(ACCESS_COARSE_LOCATION, "") == "" and
        ACCESS_FINE_LOCATION in permissions and
        ACCESS_COARSE_LOCATION in permissions,
    )
    bluetooth_permission_checks(report, manifest_text)
    service_types = foreground_service_types(
        manifest_text, "com.obot.app.service.ObotAccessibilityService",
    )
    report.add(
        "无障碍前台服务叠加 microphone",
        service_types == {"specialUse", "microphone"},
        "|".join(sorted(service_types)),
    )
    report.add("APK 体积为正", apk_size > 0, f"{apk_size} 字节")
    return report


def find_apk(build_dir: Path, variant: str) -> Path:
    wanted = [part.lower() for part in ("standalone",) if part in variant.lower()]
    debug = variant.lower().endswith("debug")
    release = variant.lower().endswith("release")
    candidates = []
    for apk in (build_dir / "outputs" / "apk").rglob("*.apk"):
        text = str(apk).lower()
        if wanted and not all(part in text for part in wanted):
            continue
        if debug and "debug" not in text:
            continue
        if release and "release" not in text:
            continue
        candidates.append(apk)
    if not candidates:
        raise FileNotFoundError(f"未找到 {variant} APK：{build_dir / 'outputs' / 'apk'}")
    return max(candidates, key=lambda path: path.stat().st_mtime)


def find_merged_manifest(build_dir: Path, variant: str) -> Path:
    matches = [
        path for path in (build_dir / "intermediates").rglob("AndroidManifest.xml")
        if "merged" in str(path).lower() and variant.lower() in str(path).lower()
    ]
    if not matches:
        raise FileNotFoundError(f"未找到 {variant} 合并 Manifest：{build_dir / 'intermediates'}")
    return max(matches, key=lambda path: path.stat().st_mtime)


def read_entries(apk: Path) -> dict[str, bytes]:
    """返回全部 zip 条目名；只为小体积清单/镜像读取内容，避免把 80MB 模型读进内存。"""
    entries: dict[str, bytes] = {}
    with zipfile.ZipFile(apk) as archive:
        for info in archive.infolist():
            if info.is_dir():
                continue
            should_read = (
                info.filename.startswith("assets/firmware/")
                or info.file_size <= 4 * 1024 * 1024
            )
            entries[info.filename] = archive.read(info.filename) if should_read else b""
    return entries


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--build-dir", type=Path, required=True, help="`:app` 模块 build 目录")
    parser.add_argument("--variant", required=True, help="例如 standaloneDebug")
    args = parser.parse_args(argv)
    try:
        apk = find_apk(args.build_dir, args.variant)
        manifest = find_merged_manifest(args.build_dir, args.variant)
    except FileNotFoundError as error:
        print(f"APK 结构门禁失败：{error}", file=sys.stderr)
        return 2
    entries = read_entries(apk)
    manifest_text = manifest.read_text(encoding="utf-8")
    report = evaluate_standalone(entries, apk.stat().st_size, manifest_text)
    report.apk = str(apk)
    for line in report.checks:
        print(line)
    for line in report.failures:
        print(line, file=sys.stderr)
    print(
        f"standalone APK 结构门禁{'通过' if report.ok else '失败'}：{apk.name} "
        f"{apk.stat().st_size} 字节（{apk.stat().st_size / 1024 / 1024:.2f} MiB）",
    )
    return 0 if report.ok else 1


if __name__ == "__main__":
    raise SystemExit(main())
