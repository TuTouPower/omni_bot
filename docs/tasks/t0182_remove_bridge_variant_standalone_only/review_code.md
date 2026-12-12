# Task review t0182（reviewer_focus: 代码）

- task：`t0182_remove_bridge_variant_standalone_only`
- spec：`docs/tasks/t0182_remove_bridge_variant_standalone_only/task.md`
- diff_anchor：`ff5d30e269b1d79c59452d060c96a467d8df2132`
- target：`git diff ff5d30e269b1d79c59452d060c96a467d8df2132`
- round：1
- reviewed_at：2026-12-12T03:35:00+08:00

reviewed_scope: 851b1aa8856c9047

## Findings

### t0182_code_f0001 - AC-0006 文档与发现脚本仍残留 bridge 变体现行契约描述

- 严重度：important
- 锚点：AC-0006（README/蓝图/指南/发现脚本不再出现 bridge 变体运行契约描述）
- 位置：`README.md:5`；`docs/blueprint/architecture.md:9`；`docs/blueprint/architecture.md:42`；`docs/guides/open_api.md:58`；`assets/user_skill/obot/scripts/find_devices.sh:172`；`assets/user_skill/obot/scripts/find_devices.py:203`；`assets/user_skill/obot/scripts/find_devices.ps1:55`
- 问题：多处仍以现行口径描述已删除变体，与 AC-0006 语义不符。`README.md:5` 仍称「同一代码库产出两个构建变体」并描述 bridge 不含 ASR/JNI 与 VLM 任务流；`docs/blueprint/architecture.md:9` 分层表仍写「双构建变体：standalone 与 bridge」，`architecture.md:42` 边界条仍以现行不变量口吻写两变体按 flavor 物理隔离；`docs/guides/open_api.md:58` 仍写「bridge 返回 vlm_applicable=false」（现恒 true）。发现脚本三脚本 simulate 样本仍输出 `"edition": "bridge"`（sh/py 已实跑确认输出），与真实 `/v1/health` 恒 standalone 及契约测试已改的 standalone mock 样本不一致，外部 Agent 按 simulate 样本理解 edition 字段会被误导。
- 建议：改写上述现行表述为单变体口径（历史结论句保留须带明确历史标记）；三发现脚本 simulate 样本 edition 改为 standalone。

### t0182_code_f0002 - EDITION_BRIDGE 常量零引用残留

- 严重度：minor
- 锚点：死代码
- 位置：`src/app/src/main/java/com/obot/app/api/lan_discovery.kt:42`
- 问题：全仓 grep 确认 `EDITION_BRIDGE` 仅定义处出现，无任何生产或测试引用；其旁 `EDITION_STANDALONE` 为现行 edition 取值。删除 bridge 变体后该常量无消费者，保留只误导后续维护者以为仍存在 bridge edition 取值面。
- 建议：删除该常量。

### t0182_code_f0003 - 接口与清单注释仍描述已删除的 bridge 语义

- 严重度：minor
- 锚点：文档与实现不一致
- 位置：`src/app/src/main/java/com/obot/app/api/open_api_runtime.kt:30`；`src/app/src/main/java/com/obot/app/api/open_api_runtime.kt:84`；`src/app/src/main/java/com/obot/app/api/open_api_runtime.kt:125`；`src/app/src/main/AndroidManifest.xml:90`；`src/app/src/main/java/com/obot/app/ui/bridge_home_activity.kt:47`
- 问题：注释与现行实现矛盾。`open_api_runtime.kt:84` 称 bridge 变体标记 VLM 不适用，但 `ApiReadiness.toJson` 现恒输出 `vlm_applicable=true`；`:125` 称 bridge 路由在控制层前被 501 拦截，现仅极简运行时门禁回 501；`:30` 称极简开关按 bridge 语义收口，语义源已随变体删除。`AndroidManifest.xml:90` 注释引用已删除的 bridge 清单叠加层；`bridge_home_activity.kt:47` 类文档仍称该类为 bridge 变体专属，现为 standalone 极简模式面板（非范围明确保留该类，注释未同步）。
- 建议：注释改写为极简运行时模式与 standalone 单变体口径。

## 结论

- 本轮新发现：3 条（important 1、minor 2）
- 未进表的提示：
    - 文件过大（不进表）：`src/app/src/main/java/com/obot/app/api/open_api_controller.kt` 1598 行、`src/app/src/test/java/com/obot/app/api/api_full_surface_test.kt` 1559 行，均超阈值但本 task 对两文件均为净减行数，按规则不进 finding，仅提示存量体积。
    - 圈复杂度：本 task 无新增高复杂度函数，`MinimalUnsupportedRoutes.matches` 为线性集合判断；存量大函数的分支经本 task 净减，未恶化。无未进表复杂度项。
    - 残留死配置（观察）：`scripts/sync_firmware_asset.py` 仍保留 `--flash-size 4M` 通用档（`FLASH_SLOT_BYTES["4M"]`），`.gitignore:47` 仍忽略已删除的 bridge 固件资产目录；均无现行调用方，未见可观测行为影响，APK 固件口径不受其影响。
    - 测试层观察（归 test reviewer 判定）：`tests/unit/test_verify_apk_flavors.py:234` 的 `assert ... or True` 为恒真行，相邻的模型不打包断言真实有效，此处仅提示不判级。
    - 安全/性能/并发视角：diff 未引入外部输入处理、查询、IO 或并发路径变更，`edition` 改恒定值与变体任务删除未改变既有鉴权边界；已扫，无对应 finding。
- 总体判断：实现层主体成立（单变体构建、变体路由门禁删除且极简 501 保留、麦克风清单恢复、极简面板重定向、standalone 固件口径），但 AC-0006 的文档与发现脚本残留未清，阻断 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。diff 删除 bridge flavor 与两源集已跟踪文件、`docs/blueprint/testing.md` 的 test_cmd 已无 bridge 任务；独立重跑 ApiStandaloneRoutingTest（含 FLAVOR=standalone 断言）与 verify_apk_flavors Python 单测通过。
- AC-0002：TICK-VALID，re_verified。独立重跑 ApiStandaloneRoutingTest（health edition=standalone 且无 UNSUPPORTED_IN_BRIDGE）与 ApiFullSurfaceTest 极简模式方法（501 UNSUPPORTED_IN_MINIMAL_MODE、全功能恢复 200）均通过；代码中 bridge 分支已删、极简门禁改名保留于 open_api_controller。
- AC-0003：TICK-VALID，re_verified。主清单声明 RECORD_AUDIO 与 FOREGROUND_SERVICE_MICROPHONE 且无障碍服务类型 specialUse|microphone（src/app/src/main/AndroidManifest.xml:27,32,105），bridge 物理移除叠加层已随源集删除，本轮构建的 standalone merged manifest 实测含上述三项。
- AC-0004：TICK-VALID，re_verified。MainActivity 重定向已无变体条件；独立重跑 ReadinessCheckupTest 极简重定向方法与 BridgeHomeUiTest（含设置入口可见并打开设置面）通过。
- AC-0005：TICK-VALID，re_verified。bridge 源集目录已不存在，Gradle 仅注册 standalone 固件校验与 standalone 产物门禁；独立重跑的 test_verify_apk_flavors 覆盖 16M 槽上限与 SHA 拒绝分支并通过。
- AC-0006：TICK-VOID，re_verified。主体文档已同步，但独立 grep 与实跑确认 README/architecture/guide 仍有现行 bridge 契约表述、find_devices 三脚本 simulate 仍输出 edition=bridge（sh/py 实跑输出可见），与「不再出现」语义不符。

coverage = 6 / 6

verdict: FAIL

## Round 2 (2026-12-12T03:37:12+08:00)

reviewed_scope: 8da1777e294ef4c5

## 结论

- 前轮 finding 复核：`t0182_code_f0001` 已消除——README.md:5 改为单一变体表述、docs/blueprint/architecture.md:9 与 :42 改为单变体及 t0182 删除口径、docs/guides/open_api.md:58 改为 vlm_applicable 恒 true、find_devices 三脚本 simulate 样本 edition 均为 standalone（sh/py 实跑输出确认，ps1 静态断言覆盖）；`t0182_code_f0002` 已消除——EDITION_BRIDGE 全仓代码零残留（仅剩 progress.md 处置表提及）；`t0182_code_f0003` 已消除——open_api_runtime.kt 三处、主 AndroidManifest.xml:90、bridge_home_activity.kt:47 注释均已改写为极简运行时/standalone 单变体口径。
- 本轮新发现：0 条。修复面逐文件核查：find_devices 仅改 edition 字符串六行、主清单与 OpenApiRuntime 仅改注释行、lan_discovery 仅删零引用常量、契约测试新增 simulate edition 精确断言（加强非弱化）；未引入新行为。Round 1 未进表提示的恒真断言行已删除。
- 未进表的提示：文件过大同 Round 1（`src/app/src/main/java/com/obot/app/api/open_api_controller.kt` 1598 行、`src/app/src/test/java/com/obot/app/api/api_full_surface_test.kt` 1559 行，本 task 净减，不进 finding）；`scripts/sync_firmware_asset.py` 的 4M 通用档与 `.gitignore:47` bridge 固件忽略行仍无调用方残留（同 Round 1，无可观测行为影响）；圈复杂度无新增项。
- 总体判断：三条前轮 finding 全部以 diff 实证消除，本轮无新发现，AC-0006 打勾现成立。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。本轮重跑 ApiStandaloneRoutingTest（含 FLAVOR=standalone 断言）与 verify_apk_flavors Python 单测通过，bridge flavor 与两源集已跟踪文件删除状态未回退。
- AC-0002：TICK-VALID，re_verified。本轮重跑 ApiStandaloneRoutingTest（health edition=standalone 且无 UNSUPPORTED_IN_BRIDGE）与 ApiFullSurfaceTest 极简模式方法（501 UNSUPPORTED_IN_MINIMAL_MODE、全功能恢复 200）通过。
- AC-0003：TICK-VALID，re_verified。主清单 RECORD_AUDIO、FOREGROUND_SERVICE_MICROPHONE 与 specialUse|microphone 服务类型声明未动（本轮主清单 diff 仅注释行），bridge 移除叠加层仍不存在。
- AC-0004：TICK-VALID，re_verified。本轮重跑 ReadinessCheckupTest 极简重定向方法与 BridgeHomeUiTest 通过，MainActivity 重定向无变体条件未回退。
- AC-0005：TICK-VALID，re_verified。本轮重跑 test_verify_apk_flavors 覆盖 16M 槽上限与 SHA 拒绝分支并通过，Gradle 仅注册 standalone 固件校验未回退。
- AC-0006：TICK-VALID，re_verified。AC-0006 面 grep 扫描仅剩删除说明、类名、包名与固件目录名；find_devices.sh/py simulate 实跑输出 edition=standalone，ps1 经静态断言与契约测试覆盖，test_user_skill_contract 与 test_verify_apk_flavors 共 11 项本轮重跑通过。

coverage = 6 / 6

verdict: PASS

## Round 3 (2026-12-12T03:40:11+08:00)

reviewed_scope: 658a639f5ecf481e

## 结论

- 前轮 finding 复核：Round 2 已确认 f0001~f0003 全部消除且无未决项，本轮维持该结论。自 Round 2 指纹以来变化核实：`git diff --check`（相对 diff_anchor）现干净，`src/app/build.gradle.kts` 以单个换行收尾（末尾空行删除）；交付文件集与 Round 2 相同（38 文件），新增入索引的仅两份 review 报告与 progress.md 收尾行（指纹排除项），无交付语义变化。
- 本轮新发现：0 条。
- 未进表的提示：同 Round 2（存量大文件、同步脚本 4M 通用档与 `.gitignore:47` 残留行），无新增变化。
- 总体判断：指纹过期原因核实为末尾空白行删除，交付语义面与 Round 2 PASS 时一致。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。自 Round 2 复验以来交付 diff 仅 build.gradle.kts 末尾空行删除且 git diff --check 干净，单变体构建面未变。
- AC-0002：TICK-VALID，re_verified。路由与极简门禁文件自 Round 2 无内容变化，Round 2 的 health edition 与极简 501 复验结论维持。
- AC-0003：TICK-VALID，re_verified。清单文件自 Round 2 无内容变化，麦克风权限与服务类型声明维持。
- AC-0004：TICK-VALID，re_verified。主页重定向与极简面板文件自 Round 2 无内容变化，Round 2 复验结论维持。
- AC-0005：TICK-VALID，re_verified。固件校验与资产面自 Round 2 无内容变化，standalone 单口径维持。
- AC-0006：TICK-VALID，re_verified。文档与发现脚本自 Round 2 无内容变化，simulate edition=standalone 与文档单变体口径维持。

coverage = 6 / 6

verdict: PASS
