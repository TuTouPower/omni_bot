---
tid: "t0181"
slug: "remove_device_group_and_show_board_id"
title: "移除设备分组并统一展示板子硬件 ID"
kind: "entry"
created_at: "2026-12-12T02:56:39+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0181_remove_device_group_and_show_board_id"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "5a0b33c6b5129da88ecf59aac54f93cfa76fc2b3"
spec_source_sha: "ff5d30e269b1d79c59452d060c96a467d8df2132"
depends_on: "t0182"
conflicts_with: "t0179,t0180,t0183,t0184"
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-12T03:07:01+08:00 | promoted: draft -> todo (review_level=full)
- 2026-12-12 | 分组全链路移除：配置模型收敛为仅 device_name（withDeviceName），加密快照不再写 device_group（旧快照键忽略），OpenAPI health/device 不再回分组、带该字段的 PATCH 回 400，mDNS TXT 删键；极简与设置页删分组输入，设备随机 ID 只在设置页小字展示、极简首屏不再展示。
- 2026-12-12 | 板号方案一：固件 statusJson 上报 board_id（MAC 派生 AI Fei-XXXXXX，与广播名一致，不写 NVS 别名）；Android HidStatus/快照新增 boardId 并在 BLE 快照与实时状态推送中保持，极简面板、设置页外设行、peripheral/device 端点与 mDNS peripheral 统一回读，USB 直连经 status 回读不再缺板号。
- 2026-12-12 | 并发改名测试改以 apiPort 为第二字段保持原断言强度；固件以 arduino-cli 对 esp32s3 的 unified 目标单独编译通过。
- 2026-12-12 | Round 1 双路 FAIL 后合并修复十三条：文档分组指令与文案注释清理、板号统一解析（端点/面板/设置页/已绑回退）、重连合并保留板号、极简 BLE 板号优先、固件板名单源，及端点/面板/解析/固件/负向锁定六组测试补强。AC 撤回后重验再打勾。
- 2026-12-12 | Round 2 双路复审后修复 code f0002 残余与测试 f0008/f0009：板号解析统一为快照身份匹配加已绑回退，极简面板冷启已绑回读；设置页小字精确断言与 MAC 派生/匹配单测补齐。
- 2026-12-12 | Round 3 代码复审指出 mDNS 广播未同源：广播身份改走同一 resolveBondedBoardId，补多板保留场景运行时用例后通过。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-12T07:52:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0181_code_f0001|important|已修|两份 Skill 与指南删分组入口指令，群控首步改为仅改名并以 device_id 核对|assets/user_skill/obot/SKILL.md; docs/guides/open_api.md|
|t0181_code_f0002|important|已修|板号统一解析：快照优先、已绑候选回退（AI Fei 名优先、无名 MAC 派生），端点/面板/mDNS 同源|src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt resolvedBoardId|
|t0181_code_f0003|important|已修|重连刷新与恢复轮询改为合并回写，缺字段时保留当前板号/设备名/地址，宿主活状态用例锁定保留语义|src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt mergeRefreshedSnapshot|
|t0181_code_f0004|important|已修|极简 BLE 分支改以 boardId 优先取板号（空回退广播名），补设备名为空用例|src/app/src/main/java/com/obot/app/ui/bridge_home_activity.kt|
|t0181_code_f0005|minor|已修|设置页标题/按钮与四处注释、失败文案分组表述清理|src/app/src/main/res/layout/include_settings_sheets.xml; src/app/src/main/java/com/obot/app/api/open_api_controller.kt|
|t0181_code_f0006|minor|已修|固件新增 deviceName() 访问器，statusJson 复用同一已派生字符串消除双源|src/firmware/hid_bridge/ble_hid.h; src/firmware/hid_bridge/hid_bridge.ino|
|t0181_test_f0001|important|已修|端点 board_id 经生产运行时以快照与已绑回退双路断言|src/app/src/test/java/com/obot/app/api/standalone_runtime_permission_test.kt|
|t0181_test_f0002|important|已修|极简 USB 板号与设置页板号段补界面用例|src/app/src/test/java/com/obot/app/ui/bridge_home_ui_test.kt; src/app/src/test/java/com/obot/app/ui/ReadinessCheckupTest.kt|
|t0181_test_f0003|important|已修|解析补 USB 形态与非字符串拒绝、建连传播断言、mDNS 双名优先断言|src/app/src/test/java/com/obot/app/bridge/HidProtocolTest.kt; BleHogpReadinessAndReconnectTest.kt; LanDiscoveryTest.kt|
|t0181_test_f0004|important|已修|固件板号单源补 host 源码断言（复用广播名、无重读 MAC）|tests/unit/test_firmware_board_identity.py|
|t0181_test_f0005|important|已修|极简首屏 device_id 负向锁定（全文本扫描）与设置页小字精确值断言|src/app/src/test/java/com/obot/app/ui/bridge_home_ui_test.kt; open_api_settings_ui_test.kt|
|t0181_test_f0006|minor|已修|ps1 静态契约补 device_group 负向断言|tests/unit/test_user_skill_contract.py|
|t0181_test_f0007|minor|已修|mutationError 控制字符分支断言|src/app/src/test/java/com/obot/app/agent/open_api_risk_config_test.kt|

### Round 2 (2026-12-12T07:52:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0181_code_f0002|important|已修|板号统一解析加快照身份匹配（设备名/地址命中已绑候选），极简面板冷启已绑未连回读已绑板号，端点/设置页同源|src/app/src/main/java/com/obot/app/agent/peripheral_actuator.kt resolveBondedBoardId|
|t0181_test_f0008|important|已修|设置页小字改精确值断言（命名设备 ID 全文相等）|src/app/src/test/java/com/obot/app/ui/open_api_settings_ui_test.kt|
|t0181_test_f0009|minor|已修|deriveBoardIdFromMac 与 resolveBondedBoardId 匹配/回退/空值断言|src/app/src/test/java/com/obot/app/api/lan_discovery_test.kt|

### Round 3 (2026-12-12T08:13:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0181_code_f0002|important|已修|mDNS 广播改走同一 resolveBondedBoardId（快照优先、身份命中、首候选回退），断链保留板 B 与首候选板 A 并存时广播回 B，运行时用例锁定|src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt discoveryIdentity|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`test_cmd` 分片全量通过（`pytest tests/unit` 485 passed、Gradle assemble/packageStandaloneRelease 通过且 APK 门禁通过、App 单测分片 8 包全量通过、lint 通过、模板契约 416 passed；固件 ino 以 arduino-cli esp32s3 编译通过）
- 黑盒：MEIZU 20 干净构建绝对路径安装后经 adb forward 验证：health/device 无 device_group 键且 device 回 board_id（未连为空），带分组 PATCH 回 400 未知字段、改名 200 并已还原原名，极简面板无分组输入与 device_id 文本；确定性回归 `test_testapp.py` 11/11 通过。板号真实回读需板子在线，未连态由解析与快照用例覆盖
- review：full 双路 Round 4 均 PASS（Round 1 十三条、Round 2 代码残余一条与测试三条 minor 全部已修并逐轮复核消除）
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 设备分组全链路移除，手机身份只剩设备名称（随机 ID 设置页小字），板子出厂板号经固件上报与 Android 统一解析在各面回读。

### 长期文档闭环

- 在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）：`docs/specs/lan_bridge_fleet_control.md` 已登记 t0181 并更新身份条目与新增分组移除/板号条目；`docs/blueprint/architecture.md`、`docs/guides/open_api.md`、用户侧 Skill（含模板镜像）与 `docs/blueprint/testing.md` 已同步新契约与结论。
