# Task spec

## 背景

- 来源：t0163 改名后真机迁移段偏差（手机安全锁屏，install 被拒，用户确认无法解锁按偏差登记）
- 内容：手机指纹解锁后补验：(1) 安装 `com.obot.app` 新包，导入 t0163 改名前导出的加密备份（校验值见 t0163 证据），核验可迁移配置保留（地址/风险开关），经 App 入口开启电脑控制后 `health` 可达且经新 mDNS 服务名 `_obot._tcp` 发现；(2) 板固件重刷或 OTA 升级至 `OBOT_FW_META` 构建后，`ota_info` 版本解析与内置固件比对一致（当前板仍为旧 `AIOU_FW_META` 固件，新 App 解析为空走升级提示路径，控制面不受影响）；(3) 旧包 `com.aiou.agent` 数据处置由用户确认后另行处理，本条不卸载任何包。
- 2026-12-11 用户确认：手机已解锁、板 USB 连在 Mac、允许刷固件。

## 契约区

### 范围

- 解锁态手机安装 `com.obot.app` 新包，导入 t0163 改名前导出的加密备份（826 字符，sha256=`d4f5d0a0e0c2384a6651ec6e84a64e69b330feb183abdc77daef0e0be0a4530c`）并核验可迁移配置保留。
- 经 App 入口开启电脑控制后验证 `/v1/health` 可达与 `_obot._tcp` mDNS 发现。
- 板固件经 USB 直刷（优先）或 App 无线升级至 `OBOT_FW_META` 构建，刷写前完整备份校验，刷后核验 `ota_info` 版本解析。
- 验证证据落盘本任务 `evidence/`（安装回读、health 与发现输出、刷写与 ota_info 回读）。

### 非范围

- 不卸载 `com.obot.app`、`com.aiou.agent` 或任何包，不清除任何应用数据；旧包数据处置另行由用户确认。
- 不修改生产代码；补验中发现缺陷另登草稿，不混入本任务提交。
- 不验证脱离 USB 广播与裸 hello（t0164）、物理点击与语音分项（t0169）、桌面图标视觉（t0172）。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [x] [deploy] AC-0001：解锁态安装 `com.obot.app` 新包成功，`pm path` 与版本回读可见新包，旧包 `com.aiou.agent` 数据未被触碰。
- [x] [deploy] AC-0002：导入加密备份后可迁移配置保留一致（`api_enabled=true`、8765 端口、`risk_guard_enabled=true`，对照 t0163 evidence `settings_before`）；备份文件或口令不可恢复时按 `settings_before` 在新包中重建同等配置，并于 evidence 登记偏差与原因。
- [x] [deploy] AC-0003：App 入口开启电脑控制后，`GET /v1/health` 返回 200，同网段经 `_obot._tcp` mDNS 或发现脚本探活可发现该设备且 `device_name` 可区分。
- [x] [deploy] AC-0004：刷写前完整备份经校验通过；固件升级至 `OBOT_FW_META` 构建后，`ota_info` 版本解析非空且与所刷固件版本一致。
- [x] [deploy] AC-0005：全程未卸载或清除任何包数据，旧包 `com.aiou.agent` 仍在且其加密状态未被改动（`pm list packages` 回读）。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- AC-0001 至 AC-0005：均为真机部署 AC，不可自动单测；以 adb 回读、开放 API 回读、发现脚本输出与刷写日志落盘 `evidence/` 替代验证。

## 上下文区

- 关联 spec：docs/specs/lan_bridge_fleet_control.md
- 来源：t0163 AC-0003 偏差登记（`docs/tasks/t0163_rename_to_obot/evidence/device_verify.json`）

### 有意不测

- 无线 OTA 升级路径：USB 直刷可达同一 `OBOT_FW_META` 终态时，AC-0004 以 USB 路径验收即可，不重复测无线路径。

### 测试策略

- 真机黑盒：`adb install` 与 `pm path`/`dumpsys package` 回读、备份导入与设置回读、`/v1/health` 请求、mDNS/探活发现输出、`scripts/firmware_flash.py` backup/verify/flash 日志、`ota_info` 回读比对，证据汇总落盘 `evidence/`。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

- 无。备份口令在当前 `.scratch` 未见同名留存（2026-12-11 盘点），不构成外部契约未知：AC-0002 已定义口令不可恢复时的等价重建回退路径，执行期先尝试恢复、失败即走回退并登记。

### 风险与回退

- 风险：安装再次被安全锁拒、备份口令或文件不可恢复、刷固件中断或刷错串口、刷后版本与内置资产不一致。
- 回退：固件以 `firmware_flash.py rollback` 全盘回写备份恢复；App 侧旧包全程未动，异常时直接弃用新包配置回到旧包服务，不卸任何包。

### 依赖与约束

- 前置：t0163 已 done；手机已解锁且在桌面（2026-12-11 用户确认，执行期以 adb Awake 回读复核）；板 USB 连在 Mac（串口 `cu.usbmodem84C7BB5B12482`，执行期以枚举复核）；刷板已获用户 2026-12-11 明确授权。
- 约束：禁 `adb uninstall` 与清数据（新包 `agent_state.enc` 含真实加密密钥）；禁改系统输入法等用户私有设置；备份口令只经本机环境提供，不入库不入日志。

### Finalization 时更新的 blueprint

- `docs/specs/lan_bridge_fleet_control.md`：tasks 清单登记 t0171；无长期规格正文变更时在收尾报告写 `specs_index` 处置。
