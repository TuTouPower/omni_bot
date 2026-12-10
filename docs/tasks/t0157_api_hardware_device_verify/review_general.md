# Task review t0157（reviewer_focus: 通用）

- task：`t0157_api_hardware_device_verify`
- spec：`docs/tasks/t0157_api_hardware_device_verify/task.md`
- diff_anchor：`970b9dff766209bf23e18a46e96ed65785d8581f`
- target：`git diff 970b9dff766209bf23e18a46e96ed65785d8581f`
- round：1
- reviewed_at：2026-12-11T02:11:14+08:00

reviewed_scope: f1af03e9ba57bdd9

## Round 1

静态审查（未跑 gradle/pytest、未重跑真机），以 diff anchor 与当前工作树文件直接核对为准，不采信 progress 自述。

reviewed_scope: f1af03e9ba57bdd9

## Findings

### t0157_gen_f0001 - 证据与承接草稿在派审时未入交付可见范围

- 严重度：minor
- 锚点：行为缺陷（交付可见性）：按 prompt 的 `git diff <anchor>` 看不到证据文件，且本轮开始时证据与 t0169 两文件不存在、审查中途才落盘，prompt 指纹与当前工作树重算值可能不一致，checker 可能判 scope mismatch 须重渲染重审；不影响下方 AC 证据内容本身，本 reviewer 已直接读取核对落盘文件
- 位置：`docs/tasks/t0157_api_hardware_device_verify/evidence/device_verify.json:1`、`docs/tasks/t0169_unlocked_peripheral_segments_reverify/task.md:1`
- 问题：两处文件当前仍为未跟踪状态（`git status --short` 为 `??`，对 evidence 文件的 `git diff <anchor>` 输出为空），未按 prompt 要求对明确新交付文件执行 `git add -N`；观察到 prompt 生成（02:09:04）早于两文件落盘（02:09:26）
- 建议：实施方对 evidence 文件执行 `git add -N` 入交付可见范围后重渲染 prompt 重派审查，使指纹与当前工作树一致

## 结论

- 本轮新发现：1 条
- 未进表的提示：7 视角已扫（实现正确性、安全、契约·Breaking、性能与资源、架构与可维护性、健壮性与可观测、测试与文档一致性）——diff 无生产代码（仅 `docs/blueprint/testing.md`、`docs/specs/lan_bridge_fleet_control.md` tasks 清单、task/progress 与 evidence/t0169 文档）；evidence 无 token/口令明文，仅设备号、私网地址、端口与状态回执；文件规模无异常；test_cmd 全绿数（480 单测+416 contract）为实施侧转录，本轮静态审查未独立复跑，故真机 AC 全走 trust_prior 披露
- 总体判断：偏差登记+承接草稿模式与已接受先例 t0152/t0153/t0154/t0155 一致（证据文件在仓、未达段在 AC 文本就地登记、t0169 逐项承接且外设段前置 t0164、锁屏段有用户 2026-12-11 确认无法解锁记录），AC-0003 全链有据，无未解决 critical/important，PASS（仅 f0001 minor 交付可见性问题）
- 系统性 follow-up：已有 t0169（`docs/tasks/t0169_unlocked_peripheral_segments_reverify/task.md:6` 逐项列截图 200、双定位物理点击+旧签名重放、TTS 转录回读、FLAG_SECURE 页四段，前置 t0164 见 `docs/tasks/t0164_off_usb_ble_owner_reverify/task.md:5-6`）；无新增系统性缺口建议

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。`docs/tasks/t0157_api_hardware_device_verify/evidence/device_verify.json:30-35` 状态为 not_reached_registered_deviation：板在 Mac USB 致手机侧 peripheral none、物理执行段不可达，解析层 `400 TARGET_NOT_FOUND`+候选与 launch `403 RISK_BLOCKED` 留证；双定位点击与旧签名 `409 STALE_TARGET` 未达段在 `task.md:34` 登记并由 `docs/tasks/t0169_unlocked_peripheral_segments_reverify/task.md:6` 承接（前置 t0164），真机事件未重跑
- AC-0002：TICK-VALID，trust_prior。证据 :24-28 静默 `timed_out`+随后 transcript 释放已证，TTS 转录段锁屏下仅 `timed_out` 空转录；用户确认无法解锁见证据 :37 与 `progress.md:36`，解锁后 TTS 转录回读由 t0169 task.md:6 第 (3) 项承接；真机与 TTS 未重跑
- AC-0003：TICK-VALID，trust_prior。证据 :5-12 `PATCH api_enabled=false` 完整 200 回读→LAN `/v1/health` 超时不可达→ADB UI 重开同端口 8765 health 200 且 device_id 不变，全链与 AC 字面一致；真机事件未重跑
- AC-0004：TICK-VALID，trust_prior。锁屏段证据 :13-15 真机 `403 SCREENSHOT_LOCKED` 92 字节零图像；仓内无自有 FLAG_SECURE 页（主码仅注释与错误文案引用，grep 核对无设旗页），同处理器 403 路径由既有 JVM 用例静态核对存在（`src/app/src/test/java/com/aiou/agent/api/api_full_surface_test.kt:426-430` 断言 403+零字节，对应 `src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:859-860`），真机安全页段由 t0169 task.md:6 第 (4) 项承接；JVM 用例未跑、真机未重跑
- AC-0005：TICK-VALID，trust_prior。证据 :18-22 `install -r` Success 且数据保留（device_id/地址/风险开关不变）、备份导出 200→错口令 400→正确导入 200→设置回读保留；安装后截图 200 段因安全锁回 403 已在 `task.md:38` 登记，解锁后补验由 t0169 task.md:6 第 (1) 项承接；真机事件未重跑

coverage = 0 / 5
建议合并前人工抽查 trust_prior 项

verdict: PASS

## Round 2 (2026-12-11T02:13:47+08:00)

静态审查（未跑 gradle/pytest、未重跑真机），以相对 diff_anchor 的完整 diff 与当前工作树直接核对，不采信 progress 自述。

reviewed_scope: 9a26215c8ee2aaf9

## Findings

本轮新发现：0 条。

## 结论

- 前轮 finding 复核：`t0157_gen_f0001` 已消除——evidence 与 t0169 文件现已暂存（`git status --short` 为 `A`），相对 diff_anchor 的 `git diff --stat` 共 8 文件且含 `docs/tasks/t0157_api_hardware_device_verify/evidence/device_verify.json`（38 行）与 `docs/tasks/t0169_unlocked_peripheral_segments_reverify/task.md`、`progress.md`，两文件在 diff 中可见；本轮独立重算指纹得 `9a26215c8ee2aaf9`，与重渲染 prompt 注入值一致；`docs/tasks/t0157_api_hardware_device_verify/progress.md:49-53` Round 1 处置表已记 f0001 为已修（本结论以 diff 与重算为准，不采信自述）
- 本轮新发现：0 条；7 视角已扫（实现正确性、安全、契约·Breaking、性能与资源、架构与可维护性、健壮性与可观测、测试与文档一致性），diff 仍无生产代码改动（仅 `docs/blueprint/testing.md`、`docs/specs/lan_bridge_fleet_control.md` tasks 清单、task/progress 与 evidence/t0169 文档），evidence 无 token/口令明文；本轮仅暂存与重渲染，无交付内容变化引入新问题
- 未进表的提示：无
- 总体判断：前轮唯一 minor 已消除，scope 指纹与当前工作树一致，AC-0001~AC-0005 打勾均有证据或已登记偏差承接支撑，无未解决 critical/important，PASS
- 系统性 follow-up：已有 t0169（`docs/tasks/t0169_unlocked_peripheral_segments_reverify/task.md:6` 四段补验，前置 t0164）；无新增

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。`docs/tasks/t0157_api_hardware_device_verify/evidence/device_verify.json:30-35` 状态为 not_reached_registered_deviation：板在 Mac USB 致手机侧 peripheral none、物理执行段不可达，解析层 `400 TARGET_NOT_FOUND`+候选与 launch `403 RISK_BLOCKED` 留证；双定位点击与旧签名 `409 STALE_TARGET` 未达段在 `docs/tasks/t0157_api_hardware_device_verify/task.md:34` 登记并由 `docs/tasks/t0169_unlocked_peripheral_segments_reverify/task.md:6` 承接（前置 t0164），真机事件未重跑
- AC-0002：TICK-VALID，trust_prior。证据 `docs/tasks/t0157_api_hardware_device_verify/evidence/device_verify.json:24-28` 静默 `timed_out`+随后 transcript 释放已证，TTS 转录段锁屏下仅 `timed_out` 空转录；用户确认无法解锁见证据 :37 与 `docs/tasks/t0157_api_hardware_device_verify/progress.md:36`，解锁后 TTS 转录回读由 t0169 `task.md:6` 第 (3) 项承接；真机与 TTS 未重跑
- AC-0003：TICK-VALID，trust_prior。证据 `docs/tasks/t0157_api_hardware_device_verify/evidence/device_verify.json:5-12` `PATCH api_enabled=false` 完整 200 回读→LAN `/v1/health` 超时不可达→ADB UI 重开同端口 8765 health 200 且 device_id 不变，全链与 AC 字面一致；真机事件未重跑
- AC-0004：TICK-VALID，trust_prior。锁屏段证据 `docs/tasks/t0157_api_hardware_device_verify/evidence/device_verify.json:13-15` 真机 `403 SCREENSHOT_LOCKED` 92 字节零图像；仓内无自有 FLAG_SECURE 页，同处理器 403 路径由既有 JVM 用例静态核对存在（`src/app/src/test/java/com/aiou/agent/api/api_full_surface_test.kt:419-430` 断言 locked/secure 两路 403+零字节），真机安全页段由 t0169 `task.md:6` 第 (4) 项承接；JVM 用例未跑、真机未重跑
- AC-0005：TICK-VALID，trust_prior。证据 `docs/tasks/t0157_api_hardware_device_verify/evidence/device_verify.json:18-22` `install -r` Success 且数据保留（device_id/地址/风险开关不变）、备份导出 200→错口令 400→正确导入 200→设置回读保留；安装后截图 200 段因安全锁回 403 已在 `docs/tasks/t0157_api_hardware_device_verify/task.md:38` 登记，解锁后补验由 t0169 `task.md:6` 第 (1) 项承接；真机事件未重跑

coverage = 0 / 5
建议合并前人工抽查 trust_prior 项

verdict: PASS
