import hashlib
import importlib.util
import io
import tarfile
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[2]
SCRIPT = ROOT / "scripts" / "fetch_asr_models.py"


def load_script():
    spec = importlib.util.spec_from_file_location("fetch_asr_models", SCRIPT)
    module = importlib.util.module_from_spec(spec)
    assert spec.loader is not None
    spec.loader.exec_module(module)
    return module


def test_sha256_and_verification_reject_mismatch(tmp_path):
    module = load_script()
    target = tmp_path / "asset.bin"
    target.write_bytes(b"offline-asr")
    digest = module.sha256_file(target)
    module.verify_sha256(target, digest, "测试资产")
    with pytest.raises(ValueError):
        module.verify_sha256(target, "0" * 64, "测试资产")
    with pytest.raises(FileNotFoundError):
        module.verify_sha256(tmp_path / "missing.bin", digest, "测试资产")


def test_download_reuses_verified_cache_without_network(tmp_path):
    module = load_script()
    cached = tmp_path / "cached.bin"
    cached.write_bytes(b"cached-model")
    digest = module.sha256_file(cached)
    result = module.download("http://127.0.0.1:1/never", cached, digest)
    assert result == cached
    assert cached.read_bytes() == b"cached-model"


def test_check_destination_reports_missing_assets(tmp_path, monkeypatch, capsys):
    module = load_script()
    monkeypatch.setattr(module, "ASSETS_DIR", tmp_path / "assets")
    monkeypatch.setattr(module, "MODEL_DEST", tmp_path / "modelsrc" / "asr" / "model.int8.onnx")
    monkeypatch.setattr(module, "JNI_DIR", tmp_path / "jni")
    assert module.check_destination() == 2
    assert "检查失败" in capsys.readouterr().err


@pytest.mark.skipif(
    not (ROOT / "local" / "sherpa" / "sherpa-onnx-paraformer-zh-small-2024-03-09.tar.bz2").is_file(),
    reason="本地模型缓存未就绪",
)
def test_install_model_from_real_cache(tmp_path, monkeypatch):
    module = load_script()
    monkeypatch.setattr(module, "ASSETS_DIR", tmp_path / "assets")
    monkeypatch.setattr(module, "MODEL_DEST", tmp_path / "modelsrc" / "asr" / "model.int8.onnx")
    module.install_model(
        ROOT / "local" / "sherpa" / "sherpa-onnx-paraformer-zh-small-2024-03-09.tar.bz2"
    )
    assert (tmp_path / "modelsrc" / "asr" / "model.int8.onnx").is_file()
    assert (tmp_path / "assets" / "tokens.txt").is_file()


def _make_tar(path: Path, members: dict[str, bytes]) -> Path:
    archive = path / "fake.tar.bz2"
    with tarfile.open(archive, "w:bz2") as handle:
        for name, data in members.items():
            info = tarfile.TarInfo(name)
            info.size = len(data)
            handle.addfile(info, io.BytesIO(data))
    return archive


def test_install_model_from_fake_tar(tmp_path, monkeypatch):
    module = load_script()
    model = b"fake-model"
    tokens = b"fake-tokens"
    monkeypatch.setattr(module, "ASSETS_DIR", tmp_path / "assets")
    monkeypatch.setattr(module, "MODEL_DEST", tmp_path / "modelsrc" / "asr" / "model.int8.onnx")
    monkeypatch.setattr(module, "MODEL_FILE_SHA256", hashlib.sha256(model).hexdigest())
    monkeypatch.setattr(module, "TOKENS_FILE_SHA256", hashlib.sha256(tokens).hexdigest())
    archive = _make_tar(tmp_path, {"pkg/model.int8.onnx": model, "pkg/tokens.txt": tokens})
    module.install_model(archive)
    assert (tmp_path / "modelsrc" / "asr" / "model.int8.onnx").read_bytes() == model
    assert (tmp_path / "assets" / "tokens.txt").read_bytes() == tokens


def test_install_model_rejects_checksum_mismatch(tmp_path, monkeypatch):
    module = load_script()
    monkeypatch.setattr(module, "ASSETS_DIR", tmp_path / "assets")
    monkeypatch.setattr(module, "MODEL_DEST", tmp_path / "modelsrc" / "asr" / "model.int8.onnx")
    monkeypatch.setattr(module, "MODEL_FILE_SHA256", "0" * 64)
    monkeypatch.setattr(module, "TOKENS_FILE_SHA256", "0" * 64)
    archive = _make_tar(
        tmp_path,
        {"pkg/model.int8.onnx": b"bad-model", "pkg/tokens.txt": b"bad-tokens"},
    )
    with pytest.raises(ValueError):
        module.install_model(archive)


def test_install_android_libs_from_fake_tar(tmp_path, monkeypatch):
    module = load_script()
    monkeypatch.setattr(module, "JNI_DIR", tmp_path / "jni")
    monkeypatch.setattr(module, "ANDROID_SO_FILES", ("libtest.so",))
    archive = _make_tar(
        tmp_path,
        {"pkg/jniLibs/arm64-v8a/libtest.so": b"fake-so"},
    )
    module.install_android_libs(archive)
    assert (tmp_path / "jni" / "libtest.so").read_bytes() == b"fake-so"
