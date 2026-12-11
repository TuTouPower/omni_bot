---
tid: "t0176"
slug: "asr_model_dynamic_download"
title: "standalone 模型动态下载：包内不再内置 ASR 模型"
kind: "entry"
created_at: "2026-12-11T21:10:37+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0176_asr_model_dynamic_download"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "02451025df49f276be93136f0153aa4954dab20d"
spec_source_sha: "02451025df49f276be93136f0153aa4954dab20d"
depends_on: ""
conflicts_with: ""
note: "用户选型：先做模型下载、JNI 内置。standalone APK 132MB→约50MB；模型 82MB 经固定 URL+SHA256 下载到私有目录，tokens 仍内置"
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-11T21:10:57+08:00 | promoted: draft -> todo (review_level=full)
- 2026-12-11T21:20+08:00 | 托管：本仓公开 Release `asr-model-paraformer-zh-small-2024-03-09-v1` 上传 model.int8.onnx（81828675B，SHA 与 fetch 常量一致），直链 302 可达。
- 2026-12-11T21:25+08:00 | 实现：模型提供者改为已下载优先（私有目录+marker）→包内资产回退→MODEL_NOT_DOWNLOADED 明确错误；新增 AsrModelDownloader（流式+SHA+原子重命名+单飞锁）；设置唤醒词页加模型状态/下载按钮；standalone 打包排除模型、verifyAsrAssets 只校验 tokens+JNI、verify_apk_flavors 增加模型不得在包内断言；fetch 脚本模型改落 modelsrc（仅上传源/开发备料，.gitignore 覆盖）。
- 2026-12-11T21:30+08:00 | 真机：新装包删 files/asr 模拟全新→设置页显示未下载→点下载 10 秒级完成→落盘 SHA 与常量一致、重启仍就绪；就绪后一次手动收音仍空转录（t0175 症状与模型存在无关，记录归 t0175）。门禁：standalone 全量单测 + testapp 单测全绿，APK 50526616B 且结构门禁通过。
- 2026-12-11T21:40+08:00 | Round 1 双轴 FAIL 修复：模型排除加 MergeAssets 后置删除强制层 + standaloneRelease 产物门禁注册（debug/release 均拦模型在包内）；下载器加期望字节硬顶与 10 分钟总时长上限（时钟可注入）；设置页下载接 isCancelled（离页置位）；rename 失败删 .part；结构门禁加 ≤60MiB 断言与超限用例；fetch 注释订正 modelsrc 落点。测试补：真 provider 未下载 status/ensure 抛 MODEL_NOT_DOWNLOADED、引擎传播、downloadModel 短路、进度单调/大小上限/超时四例。修复后 debug 48MiB / release 47.8MB 均无模型条目且双门禁通过，送 Round 2 重审。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-11T21:35:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0176_code_f0001|important|已修|MergeAssets 后置删除强制排除模型 + standaloneRelease 产物门禁注册，fetch 落点 modelsrc 仅第一层|src/app/build.gradle.kts MergeAssets 钩子|
|t0176_code_f0002|important|已修|下载器加期望字节硬顶（声明与流式双检）+ 10 分钟总时长上限，时钟可注入单测覆盖|asr_model_downloader.kt expectedBytes/maxDurationMs|
|t0176_code_f0003|minor|已修|设置页下载传 isCancelled（AtomicBoolean 离页置位）|AgentSettingsActivity btnDownloadAsrModel|
|t0176_code_f0004|minor|已修|rename 失败删 .part 再抛错|offline_asr_engine.kt downloadModel|
|t0176_code_f0005|minor|已修|standalone 门禁加 APK ≤60MiB 断言与超限用例|scripts/verify_apk_flavors.py|
|t0176_code_f0006|minor|已修|fetch 脚本注释订正 modelsrc 落点|scripts/fetch_asr_models.py 头注|
|t0176_test_f0001|important|已修|补真 provider 未下载三测：status 详情、ensureReady 抛 MODEL_NOT_DOWNLOADED、引擎传播 Failure|AsrAssetProviderDownloadTest|
|t0176_test_f0002|minor|已修|成功例进度断言加单调递增校验|AsrModelDownloaderTest|
|t0176_test_f0003|minor|已修|补 downloadModel 已就绪短路测（不触网、进度终值 100）|AsrAssetProviderDownloadTest|

### Round 2 (2026-12-11T21:45:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0176_code_f0007|minor|已修|`onDestroy` 开头置位 `asrDownloadCancelled`，旋转销毁重建不再续跑持有单飞锁|AgentSettingsActivity.kt onDestroy|
|t0176_test_f0004|minor|撤回|asset fallback 正向分支在发布构建内不可达（模型经 modelsrc 落点+MergeAssets 删除双层排除），copyAsset 存量逻辑未改且既有安装走 marker 短路已测；为不可达分支强造测试接缝属过度设计|evidence/device_verify.json ac0002|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`:app:testStandaloneDebugUnitTest` 全量绿（843 tests，含新增 AsrModelDownloaderTest 6 例与 AsrAssetProviderDownloadTest 3 例）；`pytest tests/unit/test_verify_apk_flavors.py tests/unit/test_asr_model_fetch.py` 14 passed、1 skipped；debug/release 两变体 assemble 成功且产物门禁通过（debug 48MiB、release 47.8MB，均无模型条目）。
- 黑盒：真机见 [`evidence/device_verify.json`](evidence/device_verify.json)（全新状态下载至就绪、落盘 SHA 与常量一致、重启仍就绪；就绪后收音仍空归 t0175）。
- review：full 双轴三轮——R1 双 FAIL（重要项：排除无强制、下载无上限、真 provider 未下载分支无测）→ 修复 → R2 双 PASS（各新 minor 1 条）→ R3 双 PASS 零新发现，指纹 `7ced745d22c2acf7`。
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- standalone 包体 132MB→约50MB：ASR 模型改为运行时经本仓 Release 固定 URL+SHA 动态下载（JNI 内置不变），三层排除强制模型不进包，设置页可下载/重试，就绪状态持久；极简模式开关承接 t0177。

### 长期文档闭环

- specs_index：`docs/specs/standalone_voice_assistant.md` front matter `tasks` 已补登记 t0176；`docs/blueprint/testing.md` 已同步包体与下载结论；无 spike。
