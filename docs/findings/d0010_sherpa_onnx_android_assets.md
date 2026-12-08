---
did: "d0010"
slug: "sherpa_onnx_android_assets"
created_at: "2026-12-09T01:20:00+08:00"
---

# d0010 sherpa-onnx v2.0.3 Android 运行时与 Paraformer-zh-small 离线模型资产

- 来源：t0119 task 实施前契约核实
- 结论：
    - 运行时：`sherpa-onnx v2.0.3` 官方 Android 预编译包 `sherpa-onnx-v2.0.3-android.tar.bz2`（SHA-256 `2a30b222abae6d5cf544df4a1c27944279449c25dbb9c755097189cb45db1df0`）包含 `jniLibs/arm64-v8a/libonnxruntime.so`、`libsherpa-onnx-jni.so`、`libsherpa-onnx-c-api.so`、`libsherpa-onnx-cxx-api.so`；Kotlin API 位于同版本源码 `sherpa-onnx/kotlin-api`，包名 `com.k2fsa.sherpa.onnx`，`OfflineRecognizer` 通过 `System.loadLibrary("sherpa-onnx-jni")` 加载 JNI；`OfflineRecognizer(assetManager = null, config = OfflineRecognizerConfig(featConfig = FeatureConfig(16000, 80), modelConfig = OfflineModelConfig(paraformer = OfflineParaformerModelConfig(model = <model.int8.onnx>), tokens = <tokens.txt>, numThreads = 2)))` 可按文件路径加载，`createStream()` / `acceptWaveform(samples, 16000)` / `decode(stream)` / `getResult(stream).text` / `release()` 为离线识别调用序列。
    - 模型：`sherpa-onnx-paraformer-zh-small-2024-03-09.tar.bz2`（官方 URL `https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-paraformer-zh-small-2024-03-09.tar.bz2`，SHA-256 `da92b3db5218c5be53aad53e57d1b6e63e7fc98a0e054fbdd6dbe18e9c6b1450`）内 `model.int8.onnx` 约 78 MB（SHA-256 `3ef6c19369b912f7caf3cef8e545c5ccd1a33d9d7ec792a46668dc41c4b229ec`）、`tokens.txt`（SHA-256 `4b2d964e18b9cf139b473003b6698fb2ed9a2a5ec55b93daa677b28f578897aa`）；该模型为中英双语 int8 Paraformer，16 kHz 单声道 PCM 输入，支持方言。
- 证据：2026-12-09 在 Mac 上下载并解包两个官方归档，`shasum -a 256` 与 `tar tjf` 核对文件清单；阅读 `sherpa-onnx-2.0.3/sherpa-onnx/kotlin-api/{OfflineRecognizer,OfflineStream,FeatureConfig,QnnConfig,HomophoneReplacerConfig}.kt` 核实类签名与 JNI 库名。真机冷加载耗时、峰值内存与识别效果待 `t0119` AC-0005 实测。
- 影响：`t0119` 的 `scripts/fetch_asr_models.py` / Gradle 打包与 `OfflineAsrEngine` 实现；离线模型不提交 Git，按固定 URL + SHA-256 拉取到忽略目录后打包。
- 现状：有效
