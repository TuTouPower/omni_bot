# Task spec

## 背景

- 来源：2026-12-12 用户裁定 bridge 变体已经没有存在必要，以后只有 standalone，bridge 删除；本条经 `task-auto-run` 闸门 1 立项，置本轮串行链首。
- 现状：构建存在 `bridge` / `standalone` 双 product flavor（`src/app/build.gradle.kts:28-34`），`bridge` 物理移除 `RECORD_AUDIO` 与 `FOREGROUND_SERVICE_MICROPHONE`（`src/app/src/bridge/AndroidManifest.xml:5-11`）、以 `BridgeHomeActivity` 为启动入口、不提供语音与端侧任务路由（`api_edition.kt` 的 `BridgeUnsupportedRoutes` 回 501 `UNSUPPORTED_IN_BRIDGE`）、内置 4MB 无麦通用固件，`scripts/verify_apk_flavors.py` 与 `docs/blueprint/testing.md` 门禁均按双变体口径维护。
- 约束：项目零兼容性负担，直接删除 bridge 变体，不保留双变体构建、路由或资产兼容层；`BridgeHomeActivity` 本身是 standalone 极简模式主页入口（`MainActivity.redirectToMinimalHomeIfNeeded` 跳转至该面板），删除对象是 bridge 变体而非该面板。

## 契约区

### 范围

- 构建：删除 `bridge` product flavor 与其全部变体配置，构建只剩 standalone 一套产物与任务（含 `bundle` / `packageRelease` 等变体任务收敛为单变体口径）；删除 `src/bridge` 源集与 `src/testBridge` 源集，`BridgeHomeUiTest` 等原 bridge 源集测试迁入主测试源集后继续运行；删除 `scripts/verify_apk_flavors.py` 的 bridge 分支，校验只剩 standalone 口径（ASR/JNI 内置、麦克风权限在册、固件资产完整）。
- 接口：删除 `ApiEdition.BRIDGE` 与 `BridgeUnsupportedRoutes`，`/v1/health` 的 `edition` 恒为 `standalone`；`tasks`、`vlm-profiles`、`wake-words`、`voice/listen`、`voice/transcript` 不再因构建变体回 501，极简运行时模式的 501 门禁（t0177 语义）保持不变。
- 清单与固件：删除 bridge 清单物理移除麦克风权限的叠加层，merged manifest 中 `RECORD_AUDIO` 与前台麦克风服务类型保留 standalone 声明；删除 bridge 通用 4MB 固件资产与 `sync_firmware_asset.py` 的 bridge 路径，只保留 standalone 合一固件打包口径。
- 文档与用户侧契约：`README.md`、`docs/blueprint/testing.md`（含 `test_cmd` 删除 bridge 构建/测试/lint 任务）、`docs/blueprint/architecture.md`、`docs/guides/open_api.md`、`assets/user_skill/obot/SKILL.md` 与发现脚本不再描述 bridge 变体与 `UNSUPPORTED_IN_BRIDGE` 矩阵。

### 非范围

- 不删除 `BridgeHomeActivity` 面板与极简运行时开关；极简模式保留的路由门禁归 t0180 第一批处理解封范围外条目。
- 不处理必选前置（t0179）、可选权限能力（t0180 系列）与设备分组移除（t0181）的业务逻辑。
- `.repo_template` 下其余模板资产不动；`obot-api` 镜像 skill 因 `test_user_skill_contract` 的同步契约随用户侧 Skill 同步改动。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [x] AC-0001：构建系统只存在 standalone 变体：无 bridge flavor 与 bridge 变体任务，`src/bridge` 与 `src/testBridge` 源集已删除，`test_cmd` 中 bridge 构建/测试/lint 任务全部移除且门禁命令可运行，`verify_apk_flavors.py` 只剩 standalone 校验口径。
- [x] AC-0002：`/v1/health` 回 `edition=standalone`；不存在 `UNSUPPORTED_IN_BRIDGE` 响应，`tasks`/`vlm-profiles`/`wake-words`/`voice/listen`/`voice/transcript` 不因变体被 501，极简模式开时该组路由仍按极简门禁语义回 501 的行为不变。
- [x] AC-0003：merged manifest 含 `RECORD_AUDIO` 与麦克风前台服务类型声明，清单中不存在对麦克风权限的物理移除叠加。
- [x] AC-0004：standalone 极简模式主页仍跳转 `BridgeHomeActivity` 面板（跳转不再依赖变体条件），全功能主页与极简面板双模式均可达。
- [x] AC-0005：APK 内置固件只含 standalone 合一固件，bridge 通用 4MB 固件资产与同步脚本 bridge 路径已删除，固件资产校验通过。
- [x] AC-0006：`README.md`、长期蓝图、指南与用户侧 Skill 及发现脚本中不再出现 bridge 变体运行契约描述，`find_devices` 三脚本 `--simulate` 契约自检通过。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- 全部 AC 可自动测试：构建任务清单、merged manifest、路由矩阵单测与脚本自检覆盖；真机仅需复核极简面板可达（归入日常真机回归，非本 task 门禁）。

## 上下文区

- 关联 spec：docs/specs/lan_bridge_fleet_control.md
- 来源：2026-12-12 用户裁定（task-auto-run 闸门 1），bridge 变体删除

### 有意不测

- 旧 bridge APK 用户升级：零兼容原则，不保留桥接变体升级路径，不测。

### 测试策略

- 更新后的 `test_cmd` 全量门禁（Android 构建/单测/lint、打包校验、Python 单测、模板契约测试）+ 路由矩阵相关 JVM 单测 + `find_devices` simulate 自检。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

- 无

### 风险与回退

- 风险：误删共享源集、构建脚本或测试源集导致 standalone 构建回归；路由集合删除时误伤极简运行时门禁。
- 回退：本 task 实现 commit 不合入主干即回退，分支与 worktree 保留现场，无数据迁移。

### 依赖与约束

- 无前置依赖，串行链首。零兼容：不保留 bridge 变体任务、资产或路由兼容。
- 后续 t0179 / t0180 / t0181 均在本 task 完成后的构建基线上立项与实施。

### Finalization 时更新的 blueprint

- `docs/blueprint/testing.md`：删除 bridge 变体相关门禁条目与结论段落口径，记录删除结论
- `docs/blueprint/architecture.md`：双变体隔离条目收敛为 standalone 单变体
- `docs/specs/lan_bridge_fleet_control.md`：变体边界条目更新
