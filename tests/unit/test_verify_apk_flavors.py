"""standalone APK 结构门禁脚本的离线单测（t0182 删除 bridge 变体口径）。"""

import hashlib
import importlib.util
import json
import zipfile
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[2]
SCRIPT = ROOT / "scripts" / "verify_apk_flavors.py"


def load_script():
    spec = importlib.util.spec_from_file_location("verify_apk_flavors", SCRIPT)
    module = importlib.util.module_from_spec(spec)
    assert spec.loader is not None
    spec.loader.exec_module(module)
    return module


def firmware_entries(version: str = "0.5.0", size: int = 512) -> tuple[dict[str, bytes], bytes]:
    image = bytearray(b"\x5a" * size)
    image[0] = 0xE9
    image[1] = 4
    manifest = {
        "schema": 1,
        "version": version,
        "chip": "esp32-s3",
        "chipId": 9,
        "fileName": "firmware.bin",
        "sizeBytes": len(image),
        "sha256": hashlib.sha256(image).hexdigest(),
    }
    return {
        "assets/firmware/manifest.json": json.dumps(manifest).encode("utf-8"),
        "assets/firmware/firmware.bin": bytes(image),
    }, bytes(image)


DEFAULT_MODERN_BLUETOOTH = (
    "android.permission.BLUETOOTH_SCAN",
    "android.permission.BLUETOOTH_CONNECT",
)
DEFAULT_LEGACY_BLUETOOTH = {
    "android.permission.BLUETOOTH": "30",
    "android.permission.BLUETOOTH_ADMIN": "30",
    "android.permission.READ_EXTERNAL_STORAGE": "32",
    "android.permission.WRITE_EXTERNAL_STORAGE": "29",
}


def manifest_xml(
    permissions: list[str] | None = None,
    service_type: str = "specialUse|microphone",
    bounded: dict[str, str] | None = None,
    modern: tuple[str, ...] = DEFAULT_MODERN_BLUETOOTH,
    scan_never_for_location: bool = True,
) -> str:
    permissions = list(permissions or [])
    bounded = DEFAULT_LEGACY_BLUETOOTH if bounded is None else bounded
    permission_nodes = "".join(
        f'<uses-permission android:name="{name}" />' for name in permissions
    )
    permission_nodes += "".join(
        (
            (
                f'<uses-permission android:name="{name}" android:usesPermissionFlags="neverForLocation" />'
                if scan_never_for_location
                else f'<uses-permission android:name="{name}" />'
            )
            if name == "android.permission.BLUETOOTH_SCAN"
            else f'<uses-permission android:name="{name}" />'
        )
        for name in modern
    )
    permission_nodes += "".join(
        f'<uses-permission android:name="{name}" android:maxSdkVersion="{api}" />'
        for name, api in bounded.items()
    )
    return (
        '<manifest xmlns:android="http://schemas.android.com/apk/res/android">'
        f"{permission_nodes}"
        "<application>"
        '<service android:name="com.obot.app.service.ObotAccessibilityService" '
        f'android:foregroundServiceType="{service_type}" />'
        "</application></manifest>"
    )


MIC_PERMISSIONS = [
    "android.permission.RECORD_AUDIO",
    "android.permission.FOREGROUND_SERVICE_MICROPHONE",
    "android.permission.READ_MEDIA_IMAGES",
    "android.permission.READ_MEDIA_VIDEO",
    "android.permission.READ_MEDIA_AUDIO",
    "android.permission.READ_MEDIA_VISUAL_USER_SELECTED",
    "android.permission.MANAGE_EXTERNAL_STORAGE",
    "android.permission.READ_CONTACTS",
    "android.permission.READ_SMS",
    "android.permission.CALL_PHONE",
    "android.permission.CAMERA",
    "android.permission.ACCESS_FINE_LOCATION",
    "android.permission.ACCESS_COARSE_LOCATION",
    "android.permission.INTERNET",
]


def standalone_entries(module) -> dict[str, bytes]:
    entries, _ = firmware_entries()
    for name in module.ASR_REQUIRED_FILES + module.STANDALONE_JNI_FILES:
        entries[name] = b"x"
    return entries


def test_manifest_requires_api30_legacy_and_api31_bluetooth_permissions():
    module = load_script()
    entries = standalone_entries(module)
    xml = manifest_xml(MIC_PERMISSIONS)
    assert module.evaluate_standalone(entries, 1024, xml).ok

    missing_legacy = module.evaluate_standalone(entries, 1024, manifest_xml(MIC_PERMISSIONS, bounded={}))
    assert any("legacy BLUETOOTH" in line for line in missing_legacy.failures)

    unbounded = module.evaluate_standalone(
        entries,
        1024,
        manifest_xml(MIC_PERMISSIONS, bounded={"android.permission.BLUETOOTH": "31"}),
    )
    assert any("legacy BLUETOOTH" in line for line in unbounded.failures)

    missing_modern = module.evaluate_standalone(
        entries,
        1024,
        manifest_xml(MIC_PERMISSIONS, modern=("android.permission.BLUETOOTH_CONNECT",)),
    )
    assert any("BLUETOOTH_SCAN" in line for line in missing_modern.failures)


def test_standalone_requires_asr_jni_mic_permissions_and_microphone_service_type():
    module = load_script()
    entries = standalone_entries(module)
    xml = manifest_xml(MIC_PERMISSIONS)
    report = module.evaluate_standalone(entries, 60 * 1024 * 1024, xml)
    assert report.ok, report.failures

    with_model = dict(entries)
    with_model[module.ASR_MODEL_FILE] = b"x"
    bundled = module.evaluate_standalone(with_model, 60 * 1024 * 1024, xml)
    assert not bundled.ok
    assert any("模型不打包" in line for line in bundled.failures)

    oversize = module.evaluate_standalone(entries, 61 * 1024 * 1024, xml)
    assert not oversize.ok
    assert any("体积" in line for line in oversize.failures)

    missing = module.evaluate_standalone(firmware_entries()[0], 60 * 1024 * 1024, xml)
    assert any("离线 ASR" in line for line in missing.failures)
    assert any("JNI" in line for line in missing.failures)

    no_mic = module.evaluate_standalone(entries, 1024, manifest_xml(["android.permission.INTERNET"]))
    assert any("RECORD_AUDIO" in line for line in no_mic.failures)


def test_standalone_rejects_missing_media_permissions_and_wrong_storage_cap():
    module = load_script()
    entries = standalone_entries(module)

    no_media = module.evaluate_standalone(
        entries,
        1024,
        manifest_xml(
            [
                "android.permission.RECORD_AUDIO",
                "android.permission.FOREGROUND_SERVICE_MICROPHONE",
                "android.permission.INTERNET",
            ]
        ),
    )
    assert any("READ_MEDIA" in line for line in no_media.failures)

    wrong_cap = module.evaluate_standalone(
        entries,
        1024,
        manifest_xml(
            MIC_PERMISSIONS,
            bounded={
                "android.permission.BLUETOOTH": "30",
                "android.permission.BLUETOOTH_ADMIN": "30",
                "android.permission.READ_EXTERNAL_STORAGE": "33",
            },
        ),
    )
    assert any("READ_EXTERNAL_STORAGE" in line for line in wrong_cap.failures)


def test_standalone_rejects_missing_camera_and_scan_flags():
    module = load_script()
    entries = standalone_entries(module)

    without_camera = [
        p for p in MIC_PERMISSIONS if p != "android.permission.CAMERA"
    ]
    report = module.evaluate_standalone(entries, 1024, manifest_xml(without_camera))
    assert any("CAMERA" in line for line in report.failures)

    no_modern = module.evaluate_standalone(
        entries,
        1024,
        manifest_xml(MIC_PERMISSIONS, modern=("android.permission.BLUETOOTH_CONNECT",)),
    )
    assert any("neverForLocation" in line for line in no_modern.failures)

    unflagged_scan = module.evaluate_standalone(
        entries,
        1024,
        manifest_xml(MIC_PERMISSIONS, scan_never_for_location=False),
    )
    assert any("neverForLocation" in line for line in unflagged_scan.failures)

    without_call = [p for p in MIC_PERMISSIONS if p != "android.permission.CALL_PHONE"]
    no_call = module.evaluate_standalone(entries, 1024, manifest_xml(without_call))
    assert any("CALL_PHONE" in line for line in no_call.failures)

    capped_location = module.evaluate_standalone(
        entries,
        1024,
        manifest_xml(
            MIC_PERMISSIONS,
            bounded={
                "android.permission.BLUETOOTH": "30",
                "android.permission.BLUETOOTH_ADMIN": "30",
                "android.permission.READ_EXTERNAL_STORAGE": "32",
                "android.permission.WRITE_EXTERNAL_STORAGE": "29",
                "android.permission.ACCESS_FINE_LOCATION": "30",
            },
        ),
    )
    assert any("定位权限" in line for line in capped_location.failures)


def test_standalone_rejects_firmware_over_16m_slot_or_hash_mismatch():
    module = load_script()
    entries = standalone_entries(module)
    entries["assets/firmware/firmware.bin"] = b"\x5a" * (module.FLASH_16M_SLOT_BYTES + 1)
    xml = manifest_xml(MIC_PERMISSIONS)
    report = module.evaluate_standalone(entries, 1024, xml)
    assert any("单槽上限" in line for line in report.failures)

    entries["assets/firmware/firmware.bin"] = b"\x5a" * 512
    report = module.evaluate_standalone(entries, 1024, xml)
    assert any("SHA-256" in line for line in report.failures)


def write_apk(path: Path, entries: dict[str, bytes]) -> Path:
    path.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(path, "w") as archive:
        for name, data in entries.items():
            archive.writestr(name, data)
    return path


def write_merged_manifest(build: Path, variant: str, xml: str) -> Path:
    manifest = (
        build
        / "intermediates"
        / "merged_manifest"
        / variant
        / "processMainManifest"
        / "AndroidManifest.xml"
    )
    manifest.parent.mkdir(parents=True, exist_ok=True)
    manifest.write_text(xml, encoding="utf-8")
    return manifest


def real_build_tree(tmp_path: Path) -> tuple[Path, Path, Path]:
    """最小真实产物树：真 zip APK + 合并 Manifest + 干扰变体，覆盖选路逻辑。"""
    module = load_script()
    build = tmp_path / "app"
    entries = standalone_entries(module)
    entries["classes.dex"] = b"dex-bytes"
    debug_apk = write_apk(build / "outputs" / "apk" / "standalone" / "debug" / "app-standalone-debug.apk", entries)
    write_apk(
        build / "outputs" / "apk" / "standalone" / "release" / "app-standalone-release-unsigned.apk",
        entries,
    )
    write_apk(
        build / "outputs" / "apk" / "bridge" / "debug" / "app-bridge-debug.apk",
        entries,
    )
    manifest = write_merged_manifest(
        build, "standaloneDebug", manifest_xml(MIC_PERMISSIONS),
    )
    write_merged_manifest(
        build, "standaloneRelease", manifest_xml(MIC_PERMISSIONS),
    )
    return build, debug_apk, manifest


def test_main_reads_real_apk_and_merged_manifest(tmp_path, capsys):
    module = load_script()
    build, debug_apk, manifest = real_build_tree(tmp_path)

    assert module.find_apk(build, "standaloneDebug") == debug_apk
    assert module.find_merged_manifest(build, "standaloneDebug") == manifest
    entries = module.read_entries(debug_apk)
    assert "classes.dex" in entries
    assert entries["assets/firmware/firmware.bin"]

    code = module.main(
        ["--build-dir", str(build), "--variant", "standaloneDebug"],
    )
    output = capsys.readouterr()
    assert code == 0, output.err
    assert "standalone APK 结构门禁通过" in output.out
    assert "app-standalone-debug.apk" in output.out


def test_main_fails_real_apk_with_model_and_requires_existing_variant(tmp_path, capsys):
    module = load_script()
    build = tmp_path / "app"
    entries = standalone_entries(module)
    entries["assets/asr/model.int8.onnx"] = b"x"
    write_apk(build / "outputs" / "apk" / "standalone" / "debug" / "app-standalone-debug.apk", entries)
    write_merged_manifest(build, "standaloneDebug", manifest_xml(MIC_PERMISSIONS))

    code = module.main(
        ["--build-dir", str(build), "--variant", "standaloneDebug"],
    )
    output = capsys.readouterr()
    assert code == 1
    assert "模型不打包" in output.err

    empty = tmp_path / "empty"
    empty.mkdir()
    assert module.main(
        ["--build-dir", str(empty), "--variant", "standaloneDebug"],
    ) == 2


REAL_BUILD_DIR = ROOT / "src" / "app" / "build"


def test_real_produced_standalone_apk_passes_when_built():
    """真实产物联动：门禁脚本对 Gradle 实际 APK 与合并 Manifest 的选路/读取必须成立。"""
    if not (REAL_BUILD_DIR / "outputs" / "apk" / "standalone" / "debug").is_dir():
        pytest.skip("尚未构建 standalone Debug APK，跳过真实产物联动")
    module = load_script()
    assert module.main(
        ["--build-dir", str(REAL_BUILD_DIR), "--variant", "standaloneDebug"],
    ) == 0
