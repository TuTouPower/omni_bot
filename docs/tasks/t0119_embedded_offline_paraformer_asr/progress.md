---
tid: "t0119"
slug: "embedded_offline_paraformer_asr"
title: "App 内置离线 Paraformer 语音识别替换云端 ASR"
kind: "entry"
created_at: "2026-12-08T17:18:41+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0119_embedded_offline_paraformer_asr"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "52b1f05a0650be51c9dfa469e2b38926a6e10817"
spec_source_sha: "4e861d847e633a3ee2337dd04d7bc69d28895ae4"
depends_on: ""
conflicts_with: "t0118"
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-09T01:30:00+08:00：完成 `sherpa-onnx v2.0.3` Android JNI + Kotlin API 内置集成与 `Paraformer-zh-small` int8 模型资产脚本；新增 `OfflineAsrEngine`（直接消费 16kHz PCM、`FLAG_START` 预热、空闲 60 秒释放、硬急停取消）与 `scripts/fetch_asr_models.py`（固定 URL/SHA-256、缓存复用、缺包报错）；删除 `AsrClient` / `AsrConfig` / `WavEncoder`、云端 ASR 配置/设置项/体检字段及对应测试，旧加密快照中的 `asr_*` 键被忽略；新增离线资产迁移/引擎生命周期测试与 `tests/unit/test_asr_model_fetch.py`。
- 2026-12-09T01:56:00+08:00：最终 APK（124 MB，含 `assets/asr/model.int8.onnx` 与 arm64 JNI）安装到魅族 20，关闭移动数据；经外设麦克风手动收音说「打开设置」，`logcat` 记录 `AiOuOfflineAsr: offline paraformer model loaded`，识别文本「打开设置」并完成任务；60 秒后记录 `offline paraformer model released after idle`。用户确认不再补验真机取消口令；取消路径由 `VoiceDialogCoordinatorTest` 离线覆盖，代码在识别到取消词时先 `cancelAll()` + `onHardStop()`。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-09T02:10:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0119_code_f0001|important|已修|`verifyAsrAssets` 从 `merge*Assets` 移到 `package*`，缺模型时 JVM 单测仍通过、APK 打包显式失败|`src/app/build.gradle.kts`|
|t0119_code_f0002|important|已修|预热完成后同样调度空闲释放，静音过滤/预热后带走音不会永久驻留原生模型|`src/app/src/main/java/com/aiou/agent/voice/offline_asr_engine.kt`|
|t0119_code_f0003|important|已修|打包校验同时检查 `arm64-v8a` 四个 `.so`，缺 JNI 库不再产出残缺 APK|`src/app/build.gradle.kts`|
|t0119_code_f0004|minor|已修|预热等待按 50ms 轮询硬急停，不再被 30 秒预热窗阻塞|`src/app/src/main/java/com/aiou/agent/voice/offline_asr_engine.kt`|
|t0119_code_f0005|minor|已修|`ReentrantLock` 串行化 `recognize` 与原生 `release`，消除并发 UAF 窗口|`src/app/src/main/java/com/aiou/agent/voice/offline_asr_engine.kt`|
|t0119_code_f0006|minor|已修|`domain.md` / `architecture.md` 的云端 ASR/WAV 与双密钥描述改为内置离线识别|`docs/blueprint/domain.md`|
|t0119_test_f0001|important|已修|与 code f0001 同修，缺模型时 JVM 单测通过、APK 打包失败|`src/app/build.gradle.kts`|
|t0119_test_f0002|important|已修|预热完成即调度空闲释放，新增预热无转写释放测试与释放计数断言|`src/app/src/main/java/com/aiou/agent/voice/offline_asr_engine.kt`|
|t0119_test_f0003|important|已修|新增 FLAG_START→preloadAsync 接线、重复预热复用与预热中硬急停取消测试|`src/app/src/test/java/com/aiou/agent/agent/StandaloneRuntimeWiringTest.kt`|
|t0119_test_f0004|minor|已修|新增 ASSET_CHECKSUM / LOAD_FAILED / EMPTY_TEXT 分支测试|`src/app/src/test/java/com/aiou/agent/voice/OfflineAsrEngineTest.kt`|
|t0119_test_f0005|important|已修|新增本地 fake tar 的 install_model/install_android_libs 与校验失败测试，不再依赖真实缓存|`tests/unit/test_asr_model_fetch.py`|
|t0119_test_f0006|minor|已修|体检缺失分支补灯位/文案断言；设置页 ASR 控件与配置字段已在编译期删除|`src/app/src/test/java/com/aiou/agent/ui/ReadinessCheckupTest.kt`|
|t0119_test_f0007|important|已修|用户明确豁免 AC-0005 剩余真机子项（取消/中英混合/释放后重载），已有最终 APK 离线识别与空闲释放证据|`docs/tasks/t0119_embedded_offline_paraformer_asr/progress.md`|

### Round 2 (2026-12-09T02:35:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0119_code_f0007|minor|已修|设置分组「模型与语音密钥」改为「模型与密钥」，architecture 去掉不存在的离线语音说明|`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt`|
|t0119_code_f0008|minor|已修|`ensureLoaded` 与 `inFlight` 置位移入 `nativeLock`，`ensureLoaded` 检查 shutdown，消除先释放后使用窗口|`src/app/src/main/java/com/aiou/agent/voice/offline_asr_engine.kt`|
|t0119_code_f0009|minor|已修|已加载模型收到新 FLAG_START 时重置 `lastUseAt` 并重排空闲释放，避免收音中释放后重新冷加载|`src/app/src/main/java/com/aiou/agent/voice/offline_asr_engine.kt`|
|t0119_test_f0008|important|已修|预热中硬急停用例改为先真实进入 `awaitPreload` 轮询再从另一线程触发 stop；旧实现 30 秒阻塞会在 2 秒内超时|`src/app/src/test/java/com/aiou/agent/voice/OfflineAsrEngineTest.kt`|

### Round 3 (2026-12-09T02:55:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0119_code_f0010|minor|已修|`ensureLoaded` 在 `shutdown` 并发时丢弃并立即释放刚创建的原生句柄；新增 shutdown-during-preload 测试|`src/app/src/main/java/com/aiou/agent/voice/offline_asr_engine.kt`|

### Round 4 (2026-12-09T03:10:00+08:00)

Round 4 零 finding。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足（用户确认不再补验取消口令真机子项）
- 测试：`pytest tests/unit` 552 项与 `:app:testDebugUnitTest` / `:testapp:testDebugUnitTest` / `assembleDebug` / `lintDebug` / 408 项契约测试全绿；模型拉取脚本 4 项通过
- 黑盒：最终 APK 在断移动数据的魅族 20 + ESP32-S3 上经外设麦克风说「打开设置」离线转写并完成任务，日志 `offline paraformer model loaded` 与 60 秒 `released after idle`；取消口令由单测覆盖，用户确认不再补验
- review：code Round 4 PASS / test Round 4 PASS，`reviewed_scope` 与当前 tip 一致；AC-0005 按用户豁免 trust_prior，无未解决 finding时填写
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 待执行时填写；遗留只写引用，不复制正文

### 长期文档闭环

在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）；无长期 spec 变更时写 `- specs_index: not_applicable: 具体原因`。正式 spike 须有 report、现存 finding、采纳结论、后续 tid 或无需后续理由；finish 会检查这些引用。

- 2026-12-09T02:00:00+08:00：用户明确表示不再补验 AC-0005 剩余真机子项（取消口令、中英混合、释放后重载），以已完成的最终 APK 安装、离线「打开设置」识别、`offline paraformer model loaded` 与 60 秒 `released after idle` 证据收尾；取消口令路径由 `VoiceDialogCoordinatorTest` 与引擎取消测试覆盖。
