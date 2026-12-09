---
tid: "t0126"
slug: "bundled_firmware_one_click_ble_ota"
title: "欧宝 App 内置配套外设固件镜像与一键蓝牙无线升级"
kind: "entry"
created_at: "2026-12-08T20:27:07+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0126_bundled_firmware_one_click_ble_ota"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "aea05bf94f308f07888aa446d8a1315107a7f8d1"
spec_source_sha: "01d3370d5ca3c11264387b4f5c19e75c659c7b62"
depends_on: "t0127"
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-09T03:24:19+08:00 | promoted: draft -> todo (review_level=full)
- 2026-12-09T18:02:54+08:00 | 实施：新增 `scripts/sync_firmware_asset.py`，从 `./src/firmware/build.sh` 产出的 `hid_bridge.ino.bin` 校验 ESP32-S3 镜像头、提取 `AIOU_FW_META` 语义版本并生成 `assets/firmware/firmware.bin` + `manifest.json`（芯片 ID、字节数、SHA-256）；Gradle 仅把 `verifyBundledFirmware` 挂到 `packageDebug`/`packageRelease`，单测不依赖内置资产。`bin` 资产以 `noCompress` 原样打包，目录被 `.gitignore` 忽略。
- 2026-12-09T18:02:54+08:00 | 实施：新增 `BundledFirmwareManifest` / `FirmwareVersion` / `BundledFirmwareLoader` / `BundledFirmwareComparator`；`StandaloneAgentHost` 连接时读取清单，设置页自动比对并置顶「一键蓝牙无线升级」，直接读取内置镜像后经清单 SHA-256、ESP32-S3 镜像头与内嵌版本三重核验才进入既有 `BleOtaClient` 双槽状态机；内置资产损坏时在 `ota_begin` 前失败。主页与运行守护给出非阻断可升级提示，手动 `.bin` 选包保留为高级入口，开放 API 新增 `/v1/peripheral/firmware-upgrade` 并复用同一互斥门禁。
- 2026-12-09T18:02:54+08:00 | 固件：`AIOU_FW_VERSION` 升至 `0.5.0` 以标识包含 `t0118`/`t0127` 能力的配套镜像；`./src/firmware/build.sh` 离线构建通过，产物应用镜像 1,214,624 字节，内置清单 SHA-256 `26033d8686a062f9c1b74a7f1c5d0dc3cd9910bf4f2966c55afbbac87c0beb6b`。
- 2026-12-09T18:08:30+08:00 | 验证：`pytest tests/unit -q` 423 passed；Gradle `:app:testDebugUnitTest :testapp:testDebugUnitTest :testapp:processReleaseMainManifest assembleDebug lintDebug` 通过；`pytest .repo_template/tests -q -m contract` 408 passed / 1 skipped。额外验证缺失内置资产时 `:app:packageDebug` 退出码 1 并打印构建指引，移除资产后完整 `:app:testDebugUnitTest` 仍通过。真机 ADB 无连接设备，`[deploy] AC-0004` 未执行。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round N (YYYY-MM-DDThh:mm:ss+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0000_code_f0000|critical/important/minor|已修/遗留/撤回|一句话|文件:行 / tNNNN|

无 finding 时写“Round N 零 finding”。

### Round 1 (2026-12-09T19:05:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0126_code_f0001|minor|遗留|分组行 UNKNOWN 时误报已最新|t0139|
|t0126_code_f0002|minor|遗留|令牌门禁接受占位/短令牌|t0139|
|t0126_code_f0003|minor|遗留|死代码（工厂接缝/重复刷新/sha256_file）|t0139|
|t0126_code_f0004|minor|遗留|版本 +build 后缀两侧不一致|t0139|
|t0126_code_f0005|minor|遗留|一键点击主线程同步读镜像算哈希|t0139|
|t0126_code_f0006|minor|遗留|FirmwareVersion equals/hashCode 不一致|t0139|
|t0126_test_f0001|minor|遗留|--check 阶段令牌三态无集成断言|t0139|
|t0126_test_f0002|minor|遗留|内置路径互斥/取消靠组合覆盖|t0139|
|t0126_test_f0003|minor|遗留|运行时资产缺失分支无用例|t0139|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：AC-0001~AC-0004 全部满足
- 测试：`pytest tests/unit -q` 通过（423 + 新增同步门禁 4 项）；Gradle 单测/构建/lint 通过；模板 contract 408 passed / 1 skipped；`./src/firmware/build.sh` 通过
- 黑盒：魅族 20 + ESP32-S3 真机：低版本 v0.4.0 自动提示可升级至内置 v0.5.0；中途发现首版内置镜像构建环境缺 `secrets.h`、令牌为空导致回连鉴权失败，已串口全盘备份（`local/esp32_backup_t0126_recovery.bin`，verify 通过、NVS 兼容）后保留 NVS 刷入修正镜像恢复鉴权，再用「重新刷写内置固件」一键 OTA 成功切换至 app1 并自检（`当前固件：v0.5.0 ｜ 分区 app1 ｜ valid`），配对与唤醒词（嗨小欧）保留
- review：Round 1 双轴 PASS，全部 minor 转 `t0139`
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- APK 内置配套固件资产同步、SHA-256/芯片/版本校验与打包门禁已落地；设置页自动版本比对、一键 BLE OTA、损坏资产发前拦截、任务互斥、手动选包高级入口与开放 API 触发均已实现并受单测覆盖。
- 回归防线：`scripts/sync_firmware_asset.py` 同步与 `--check` 两阶段均拒绝缺失/空令牌及未内嵌令牌的镜像，`tests/unit/test_sync_firmware_asset.py` 四项锁定该行为，杜绝无令牌镜像再次打包进 APK。
- 未提交、未 `finish`、未派 review。

### 长期文档闭环

- `docs/blueprint/architecture.md`、`docs/blueprint/testing.md` 与 `docs/specs/standalone_voice_assistant.md` 已更新。
- specs_index: standalone_voice_assistant.md（front matter `tasks` 已登记 `t0126`）
- spike: 无正式 spike。
