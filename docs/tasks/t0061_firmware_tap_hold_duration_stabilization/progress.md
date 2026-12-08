---
tid: "t0061"
slug: "firmware_tap_hold_duration_stabilization"
title: "外设固件单次点击按住时长加稳，降低自绘控件与软键盘漏点率"
kind: "entry"
created_at: "2026-12-07T20:24:51+08:00"
created_at_source: "git-backfill"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0061_firmware_tap_hold_duration_stabilization"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "a9a2e48fe316db0fbf1324d8f692e5352c2cf687"
spec_source_sha: "a9a2e48fe316db0fbf1324d8f692e5352c2cf687"
depends_on: ""
conflicts_with: ""
note: "来源 docs/research/ai_phone_agent_harness.md：固件单次点击按下时长从40ms加稳至80-100ms且保持急停可中断"
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 按 TDD 先在 `tests/unit/test_firmware_protocol.py`、`tests/unit/test_firmware_usb_touch.py`、`tests/unit/test_firmware_ble_touch.py`、`tests/unit/test_hid_session_firmware.py` 与 `tests/unit/hid_session/session_cases.cpp` 建立失败测试（`kTapHoldMs == 90` 区间断言及 `usb_abs`/`ble_abs`/`ble_rel` 三路径单次点击时长与按住中途 `reset`、断连、路径热切换立即释放并返回错误断言）。

- 在 `src/firmware/hid_bridge/protocol.h` 新增 `aiou::kTapHoldMs = 90` 及 `80..100ms`（`<500ms`）编译期 `static_assert`；将 `src/firmware/hid_bridge/hid_bridge.ino` 中 `Kind::kTap` 与 `Kind::kClick` 统一改为 `waitWhileControlling(aiou::kTapHoldMs)` 可中断等待并在中断/失联时立即调用 `releaseAll()` 返回明确手势中断或断连错误，保持 `hold` 默认 `650ms`、`keyboard=false` 与 `path_guard=true` 不变。

- 验证：宿主侧全部固件单测（`294 passed`）与仓库契约单测（`400 passed, 1 skipped`）通过，`AC-001` 已勾选。

- 阻塞原因与恢复入口：attempt 1 桌面沙盒未授权访问 `/Users/karson/Library/Arduino15`，暂停于 `AC-002` 离线构建。

- attempt 2 恢复与全量验证：在具备 `/Users/karson/Library/Arduino15` 访问权限的环境执行 `attempt reserve/claim`（`attempt=2`）并复用主仓已缓存的 13 套 WakeNet9 模型至 `src/firmware/hid_bridge/build/wake_models`（已 gitignore）；执行 `./src/firmware/build.sh` 离线构建通过（`Sketch uses 1212604 bytes (7%)`、`Global variables use 80956 bytes (24%)`，产出 `hid_bridge.ino.bin` 1.2M、`hid_bridge.ino.merged.bin` 16M、`srmodels.bin` 3.6M）；执行全量门禁 `py_compile` + `pytest tests/unit -q`（`535 passed`，含 294 项固件 host 单测）+ `./src/gradlew -p src :app:testDebugUnitTest :testapp:testDebugUnitTest :testapp:processReleaseMainManifest assembleDebug lintDebug`（`BUILD SUCCESSFUL`）+ `pytest .repo_template/tests -q -m contract`（`400 passed, 1 skipped`）全绿，勾选 `AC-002`。

- Round 1 审阅优化（`t0061_code_f0001`、`t0061_code_f0002`、`t0061_test_f0001`）：在 `src/firmware/hid_bridge/hid_bridge.ino` 抽出独立辅助函数 `executeSingleTap` 与 `executeRelativeClick`（降低 `runInputCommand` 分支复杂度，并在 `executeRelativeClick` 中把 `mouse.release(MOUSE_LEFT)` 置于 `if (!connected || !hidReady())` 之前以与 `executeSingleTap` 释放后复检语义对称）；`src/firmware/hid_bridge/protocol.h` 对齐 `std::uint32_t kTapHoldMs = 90`；`tests/unit/hid_session/session_cases.cpp` 在 `usb_abs tap` 控制断连子用例 `loop()` 之前直接断言 `checkReleased()`，并在拔线子用例拔线瞬间断言 `!touch_pressed && mouse_buttons == 0`。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 `pNNN` 或 follow-up tid；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。

### Round 1 (2026-12-08T04:00:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0061_code_f0001|minor|已修|抽出 `executeRelativeClick()` 并将 `mouse.release(MOUSE_LEFT)` 移至 \`if (!connected||
|t0061_code_f0002|minor|已修|将 `Kind::kTap` 与 `Kind::kClick` 抽出为 `executeSingleTap` 与 `executeRelativeClick`，`runInputCommand` 净减少分支而非净增|`src/firmware/hid_bridge/hid_bridge.ino:331-355`|
|t0061_test_f0001|minor|已修|在 `usb_abs tap` 控制断连子用例 `loop()` 之前先执行 `checkReleased()`，严格锁定命令返回前即时释放|`tests/unit/hid_session/session_cases.cpp:891-896`|

### Round 2 (2026-12-08T04:12:00+08:00)

Round 2 零 finding。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`python3 -m py_compile scripts/*.py tests/e2e/*.py`、`pytest tests/unit -q`（535 passed；Round 2 修改后重跑全部固件 host 单测 `pytest tests/unit/test_firmware_*.py tests/unit/test_hid_session_firmware.py -q` 294 passed）、`./src/gradlew -p src :app:testDebugUnitTest :testapp:testDebugUnitTest :testapp:processReleaseMainManifest assembleDebug lintDebug`（BUILD SUCCESSFUL）、`./src/firmware/build.sh` ESP32-S3 合一镜像离线构建（flash 1212740 bytes 7%、RAM 80956 bytes 24%，产出 `hid_bridge.ino.bin`/`hid_bridge.ino.merged.bin`/`srmodels.bin`）与 `pytest .repo_template/tests -q -m contract`（400 passed, 1 skipped）全绿
- 黑盒：当前未连接真机且本 task 仅涉及外设固件单次点击时长与中断状态机，按 `task.md`「可测试性声明 / 有意不测」全部 AC 通过 host C++ native 状态机单测、离线固件镜像构建与 ELF 反汇编验证完成闭环；实体真机刷机复核随后续固件升级与 `p033` 统一执行
- review：独立双审（`review_code.md` + `review_test.md`）Round 1 双 PASS 并修复全部 3 条 minor（`t0061_code_f0001`、`t0061_code_f0002`、`t0061_test_f0001`）；Round 2 双 PASS 且零 finding（`reviewed_scope: 99ddfffedd64bc90`，`AC-001`/`AC-002` 均 `TICK-VALID`）
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 新增 `aiou::kTapHoldMs = 90`（`std::uint32_t`，带 `80..100ms` 且 `<500ms` 编译期 `static_assert`），将固件 `usb_abs`/`ble_abs` 的 `tap` 与 `ble_rel` 的 `click` 抽取为 `executeSingleTap` 与 `executeRelativeClick`，统一使用 90ms 按下保持时长与 `waitWhileControlling` 可中断等待，在保持期或释放失败时立即调用 `releaseAll()` 返回中断/断连错误，并保持 `hold` 默认 650ms、`keyboard=false` 与 `path_guard=true` 契约不变。
- 补充协议边界、USB 触控时间戳及三路径时长与 `reset`/热切换/断连即时释放的 host native 单测，通过 ESP32-S3 合一固件离线构建，并同步 `docs/blueprint/architecture.md` 与 `docs/specs/standalone_voice_assistant.md`。

### 长期文档闭环

- 已在 `docs/specs/standalone_voice_assistant.md` front matter `tasks` 清单登记 `t061`，并同步 `docs/blueprint/architecture.md` 纯指针固件单次点击时长与可中断释放约定。
