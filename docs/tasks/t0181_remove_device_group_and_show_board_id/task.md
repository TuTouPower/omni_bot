# Task spec

## 背景

- 来源：2026-12-12 需求讨论用户明确要求：① 删掉「设备分组（`device_group`）」概念；② 明确区分「手机设备身份」与「板子硬件 ID」，板子采用**方案一**（不写自定义别名进板子闪存，直接统一展示芯片出厂唯一板号 `AI Fei-XXXXXX`，蓝牙与 USB 一致）。
- 内容：
    1. **彻底移除设备分组（`device_group`）**：
        - 遵循项目「零兼容性负担」原则，从 Android UI、配置存储、OpenAPI、mDNS 广播、用户侧 Skill 脚本、测试与长期文档全链路移除 `device_group`：
            - UI：`activity_bridge_home.xml`（`etBridgeDeviceGroup`）、`bridge_home_activity.kt`、`include_settings_sheets.xml`（`etDeviceGroup`、文案改回「设备名称」/「保存设备名称」）、`AgentSettingsActivity.kt`。
            - 配置与身份：`agent_config.kt`、`agent_state.kt`、`device_identity.kt`（改名校验只校验 `device_name`）。
            - OpenAPI 与局域网发现：`open_api_controller.kt`（`/v1/health`、`/v1/device`、`PATCH /v1/device` 仅接受 `device_name`）、`open_api_runtime.kt`、`standalone_open_api_runtime.kt`、`lan_discovery.kt`（`_obot._tcp` TXT 记录移除 `device_group`）。
            - 用户侧 Skill、测试与文档：`assets/user_skill/obot/SKILL.md` 与 `find_devices.py`、`find_devices.sh`、`find_devices.ps1`、`tests/unit/test_user_skill_contract.py`、Android 相关单测/UI 测试，以及 `docs/specs/lan_bridge_fleet_control.md`、`docs/blueprint/architecture.md` 等长期真相。
    2. **手机身份精简展示**：
        - 手机身份仍归属本机 App（`device_name` 由用户自定义，标识局域网里的这台手机）；界面保留「设备名称」编辑与保存，弱化或收起 32 位随机 `device_id` 的显著占位（保留在接口与发现记录中供程序稳定标识）。
    3. **板子方案一：蓝牙与 USB 统一上报并展示出厂唯一硬件 ID**：
        - 固件（`src/firmware/hid_bridge/hid_bridge.ino` 的 `statusJson()`，结合 `board_identity.h` 的 `deriveBleName(mac)`）：直接上报芯片出厂 MAC 派生的永久唯一板号（如 `board_id` / `AI Fei-XXXXXX`，与机身二维码标签一致，不引入板载自定义别名 NVS 写入）。
        - Android 端（`PeripheralStatusSnapshot`、`BridgeHomeActivity`、全功能界面、`GET /v1/peripheral`、`GET /v1/device` 与 mDNS `peripheral` TXT）：无论通过蓝牙（BLE GATT）还是 USB 线直连（USB CDC）连接板子，都统一解析并清晰展示当前已连/已绑板子的硬件 ID（`AI Fei-XXXXXX`），避免现网 USB 直连时看不到板号的问题。
    4. 本条当前为需求草稿，未修改固件、清单、生产代码或长期文档。

## 契约区

### 范围

- 彻底移除设备分组（`device_group`）：Android UI（极简面板与设置页的分组输入与文案改回只保留设备名称）、配置存储与身份校验（`agent_config`、`agent_state`、`device_identity` 只认 `device_name`）、OpenAPI（`/v1/health`、`/v1/device` 不再回分组，`PATCH /v1/device` 只接受 `device_name`，含 `device_group` 的请求按未知字段拒绝）、局域网发现（mDNS `_obot._tcp` TXT 移除分组键）、用户侧 Skill 与发现脚本、单测与长期文档全链路删除，遵循零兼容原则。
- 手机身份精简展示：设备名称编辑与保存保留；随机 `device_id` 在极简首屏不展示、设置页以小字弱化保留，接口与发现记录继续稳定携带。
- 板子方案一（已定死）：固件 `statusJson()` 直接上报芯片 MAC 派生的永久唯一板号 `AI Fei-XXXXXX`（与 BLE 广播名和机身二维码标签一致，不写任何板载自定义别名）；Android 端无论蓝牙还是 USB 直连，均统一解析并在极简面板、全功能界面、`GET /v1/peripheral`、`GET /v1/device` 与 mDNS `peripheral` TXT 展示当前已连/已绑板子的硬件 ID。

### 非范围

- 不引入板载自定义别名或 NVS 写入；不改变 `device_id` 的生成与持久化方式。
- 不处理必选前置（t0179）、可选权限能力（t0180 系列）与 bridge 删除（t0182）。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [x] AC-0001：生产代码、UI 布局、配置存档、OpenAPI 回执、mDNS TXT、用户侧 Skill 与发现脚本中不再出现 `device_group` 标识与分组入口（历史 task/review 归档与模板仓内容除外）。
- [x] AC-0002：`PATCH /v1/device` 只接受 `device_name`：仅含 `device_group` 或同时含有该字段的请求被拒绝且设备名称不被改动，设备名称的长度与控制字符校验语义保持不变。
- [x] AC-0003：极简首屏与设置页只展示设备名称编辑与保存；`device_id` 在极简首屏不出现、仅在设置页以小字保留；接口与 mDNS 记录仍携带 `device_id` 与 `device_name`。
- [x] AC-0004：固件 `status` 回执含 `AI Fei-XXXXXX` 形式的板号且与蓝牙广播名一致，板端不发生自定义别名 NVS 写入。
- [x] AC-0005：蓝牙已连、蓝牙已绑未连与 USB 直连三种形态下，极简面板、全功能界面、`GET /v1/peripheral`、`GET /v1/device` 与 mDNS `peripheral` 均能回读当前板子的同一硬件 ID，USB 直连不再缺失板号。
- [x] AC-0006：发现脚本三端输出不再含 `device_group` 键且 `--simulate` 契约自检通过，用户侧 Skill 契约测试与新行为一致。
- [x] AC-0007：设备名称的局域网改名与 mDNS 刷新、`health` 身份字段的既有语义不回归（固件 `status` 新字段与 Android 严格解析兼容）。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- 全部 AC 可自动测试：源码零残留检查、OpenAPI 与发现契约单测、固件 host 端协议测试与脚本自检覆盖；真机板号一致性归日常真机回归复核。

## 上下文区

- 关联 spec：docs/specs/lan_bridge_fleet_control.md
- 来源：无

### 有意不测

- 历史 task 归档与已完成 review 证据中的 `device_group` 字样：既成历史记录，不回溯改写。

### 测试策略

- Android JVM 单测（配置往返、身份校验、OpenAPI 与发现契约、界面文案）+ 固件协议 host 测试与构建 + 用户侧 Skill 契约测试与发现脚本 simulate；`test_cmd` 全量门禁。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

- 无：板号派生规则（MAC 后三字节大写十六进制）与既有 BLE 命名一致，已核实存在。

### 风险与回退

- 风险：配置快照全键往返有遗漏残留分组键；固件新字段被 Android 严格解析拒绝的风险；`PATCH /v1/device` 收紧后调用方批量编组脚本失效（零兼容，已确认为预期行为）。
- 回退：本 task 实现 commit 不合入主干即回退，分支与 worktree 保留现场，无数据迁移；已删分组键的快照不做向后兼容读取。

### 依赖与约束

- 前置依赖 t0182（bridge 删除后的单变体基线）落定冲突边界；与 t0179、t0180、t0183、t0184 均为同链串行关系，共享 `open_api_controller` 与面板文件。

### Finalization 时更新的 blueprint

- `docs/specs/lan_bridge_fleet_control.md`：删除分组条目，补板号统一展示条目并登记 t0181
- `docs/blueprint/architecture.md`：设备身份条目删除分组与编组语义
- `docs/guides/open_api.md`：同步 `health` / `device` / 发现字段口径
