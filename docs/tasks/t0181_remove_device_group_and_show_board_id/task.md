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
