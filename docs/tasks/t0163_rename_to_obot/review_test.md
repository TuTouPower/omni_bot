# Task review t0163（reviewer_focus: 测试）

- task：`t0163_rename_to_obot`
- spec：`docs/tasks/t0163_rename_to_obot/task.md`
- diff_anchor：`7816ec62e501e80249082aac06e9b14137f82c1a`
- target：`git diff 7816ec62e501e80249082aac06e9b14137f82c1a`
- round：1
- reviewed_at：2026-12-11T03:55:22+08:00

reviewed_scope: 40cd0d0433f474be

## Round 1 (2026-12-11T03:55:22+08:00)

reviewed_scope: 40cd0d0433f474be

### Findings

#### t0163_test_f0001 - AC-0003 打勾超出真机验证证据，安装/导入/发现段未测先绿

- 严重度：important
- 锚点：AC-0003
- 位置：`docs/tasks/t0163_rename_to_obot/task.md:37`；`docs/tasks/t0163_rename_to_obot/progress.md:53`
- 问题：AC-0003 已打勾，但证据仅覆盖改名前备份导出段；新包安装、导入恢复、经新 mDNS 服务名发现与 `health` 可达段因 `INSTALL_FAILED_USER_RESTRICTED` 未达，承接尚为 draft 的 t0171。打勾状态使未验证的设备段看似已覆盖，本轮无任何测试或回执支撑该段。
- 建议：撤回 AC-0003 打勾（或拆分已证/backup 段与设备迁移段），设备段在 t0171 完成后凭安装回执、导入回读、新 mDNS 发现与 `health` 证据重新打勾。

## 结论

- 改测方向复核：无迁就实现的改测。165 个测试文件（tests/、app/test、testBridge、testapp/test 及固件宿主探针）新旧 `assert*`/`@Test`/`def test_` 计数逐文件一致；旧名替换归一化后新旧内容 diff 为空（仅 `com.aiou.agent`→`com.obot.app` 路径段自身改名，见 `tests/unit/test_ble_gatt_uuid_contract.py:11`、`tests/unit/test_user_skill_contract.py:227`），无删断言、反转、弱化、阈值或 mock 边界变化，无新增 `.skip`/`.only`/`@Ignore`/`assert True` 类危险模式。
- 旧名残留核对：测试面文本文件不分大小写扫描 `omni|aiou` 零命中（排除 `__pycache__`）。新名断言与生产一致：`src/app/src/test/java/com/obot/app/api/lan_discovery_test.kt:87`、`src/app/src/test/java/com/obot/app/api/lan_discovery_test.kt:98` 的 `_obot._tcp` 对 `src/app/src/main/java/com/obot/app/api/lan_discovery.kt:33`；`src/app/src/test/java/com/obot/app/agent/SystemIntentTest.kt:14` 的 `obot://wake` 对 `src/app/src/main/java/com/obot/app/agent/system_intent.kt:26`。
- Skill 同步锁核对：`tests/unit/test_user_skill_contract.py:14`、`tests/unit/test_user_skill_contract.py:15` 路径改新名，`tests/unit/test_user_skill_contract.py:206` 仍断言 user 与 repo Skill 去 front-matter 后全文相等，`tests/unit/test_user_skill_contract.py:227` 仍从 controller `ROUTE_SPECS` 派生模板逐条断言；Kotlin 侧 `src/app/src/test/java/com/obot/app/api/open_api_skill_contract_test.kt:11` 读 `.agents/skills/obot-api/SKILL.md`，`src/app/src/test/java/com/obot/app/api/open_api_skill_contract_test.kt:27` 与 `:51` 从 `ROUTE_SPECS` 派生逐路由断言方法/参数/状态码，`:96` 断言 `_obot._tcp`。GATT 契约路径同步见 `tests/unit/test_ble_gatt_uuid_contract.py:11`、`:31`、`:66`；固件宿主定义同步见 `tests/unit/test_firmware_sketch.py:47` 的 `-DOBOT_HOST_TEST=1` 对 `src/firmware/hid_bridge/hid_bridge.ino:85`；e2e token 同步见 `tests/e2e/run_regression.py:392` 与 `tests/unit/test_e2e_regression.py:410` 的 `OBOT_BOT_API_TOKEN`。
- 本轮新发现：1 条（t0163_test_f0001，important）
- 未进表的提示：既有条件跳过 `tests/unit/test_asr_model_fetch.py:51`、`tests/unit/test_verify_apk_flavors.py:270` 本轮未改动、计数未变，不计 finding；本轮为静态审查（按派审要求未重跑全量门禁），AC-0002 判定基于测试结构保全证据。
- 总体判断：测试文件改动本身为纯改名、断言强度与覆盖未削弱；但 AC-0003 打勾超出真机证据，含 TICK-VOID，故 FAIL。
- 系统性 follow-up：设备迁移未达段已登记 t0171（draft），无新建建议。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。测试面 `omni|aiou` 零命中，新名断言与生产一致（`lan_discovery_test.kt:87`/`:98` 对 `lan_discovery.kt:33`，`SystemIntentTest.kt:14` 对 `system_intent.kt:26`）。
- AC-0002：TICK-VALID，re_verified。165 个测试文件断言/测试计数新旧一致且归一化 diff 为空，GATT/Skill/固件/e2e 契约断言结构未变（`test_ble_gatt_uuid_contract.py:11`、`test_user_skill_contract.py:206`、`test_firmware_sketch.py:47`、`run_regression.py:392`）。
- AC-0003：TICK-VOID，trust_prior。仅备份导出段留证（`progress.md:53`），安装/导入/新 mDNS 发现/health 段未达且承接 draft t0171，`task.md:37` 打勾超出证据。
- AC-0004：TICK-VALID，trust_prior。测试层 Skill 路径已同步锁定（`test_user_skill_contract.py:15`、`:227`；`open_api_skill_contract_test.kt:11`），模板仓 issue #113 仅见 `progress.md:59`，外部编号不可独立复验。

coverage = 2 / 4
建议合并前人工抽查 trust_prior 项

verdict: FAIL

## Round 2 (2026-12-11T03:59:37+08:00)

reviewed_scope: 569548475e82d8ba

### Findings

无（本轮 0 条新 finding）。

## 结论

- 前轮 finding 复核：t0163_test_f0001 已消除。AC-0003 偏差打勾经用户于 2026-12-11T03:56:48+08:00 在 Round 1 审查门禁明确确认，三处记载一致：`docs/tasks/t0163_rename_to_obot/task.md:37` 偏差登记含确认时间戳与承接 t0171，`docs/tasks/t0163_rename_to_obot/progress.md:37` 同记确认与 backup sha256 `d4f5d0a0e0c2384a6651ec6e84a64e69b330feb183abdc77daef0e0be0a4530c`，`docs/tasks/t0163_rename_to_obot/evidence/device_verify.json:5` 状态 `satisfied_under_user_confirmed_deviation`、`:6` 确认记录、`:11` 同值 sha256、`:19` 未达段（安装/导入/发现/health）明记承接 t0171。打勾在已确认偏离口径下成立，不再超出证据。
- 改测方向复核：无迁就实现的改测。`OBOT_API_TOKEN` 改名仅同步环境变量名字符串：生产 `tests/e2e/run_regression.py:392` 读取、`:396` 错误提示、`:431` 参数帮助均改新名，参数优先/`strip()`/缺失抛错/health 检查逻辑未动；测试 `tests/unit/test_e2e_regression.py:410` 仅 `delenv` 目标名同步，`:413` 的 `pytest.raises(HarnessApiError, match="缺少开放 API Token")` 断言强度与预期未变，无删/转/弱化；文档 `docs/blueprint/testing.md:65` 同步新名。活动面（tests/src/blueprint）`OBOT_BOT_API_TOKEN` 零命中（仅 review/progress 历史记录保留）。本轮为静态审查，未重跑门禁。
- 本轮新发现：0 条
- 未进表的提示：无
- 总体判断：前轮唯一 blocker 已按用户确认偏离口径消除，token 改名无测试削弱，全部 AC 打勾在现行契约下成立，故 PASS。
- 系统性 follow-up：无（设备迁移未达段承接 t0171，模板仓 issue #113 已登记）

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。现行面零命中口径与新名断言 Round 1 已核（`lan_discovery_test.kt` 对 `lan_discovery.kt:33`、`SystemIntentTest.kt:14` 对 `system_intent.kt:26`），本轮 token 三处引用一致（`run_regression.py:392`/`test_e2e_regression.py:410`/`docs/blueprint/testing.md:65`）。
- AC-0002：TICK-VALID，re_verified。Round 1 已核 165 个测试文件断言/测试计数与归一化 diff 保全；本轮 token 改名未删/弱化任何断言（`test_e2e_regression.py:409-414` 结构不变），静态审查未重跑全量门禁。
- AC-0003：TICK-VALID，trust_prior。用户 2026-12-11T03:56:48+08:00 确认偏差打勾，`task.md:37`/`progress.md:37`/`evidence/device_verify.json:5-6` 三处一致，backup sha256 `d4f5d0a0e0c2384a6651ec6e84a64e69b330feb183abdc77daef0e0be0a4530c` 于 `evidence/device_verify.json:11` 在册，未达段承接 t0171；真机段不可独立复验，依赖实施侧证据。
- AC-0004：TICK-VALID，trust_prior。Skill 路径同步锁定见 Round 1（`tests/unit/test_user_skill_contract.py:15`、`open_api_skill_contract_test.kt:11`），模板仓 issue #113 见 `evidence/device_verify.json:25`，外部编号不可独立复验。

coverage = 2 / 4
建议合并前人工抽查 trust_prior 项

verdict: PASS
