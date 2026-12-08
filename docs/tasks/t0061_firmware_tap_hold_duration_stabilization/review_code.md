# Task review t061（reviewer_focus: 代码）

- task：`t061_firmware_tap_hold_duration_stabilization`
- spec：`docs/tasks/t061_firmware_tap_hold_duration_stabilization/task.md`
- diff_anchor：`a9a2e48fe316db0fbf1324d8f692e5352c2cf687`
- target：`git diff a9a2e48fe316db0fbf1324d8f692e5352c2cf687`
- round：1
- reviewed_at：2026-12-08T03:59:26+08:00

reviewed_scope: 63281e404918cfb4

## Findings

|id|严重度|锚点|位置|摘要|
|---|---|---|---|---|
|t0061_code_f0001|minor|行为缺陷（释放期 BLE 通知失败未复检）|`src/firmware/hid_bridge/hid_bridge.ino:427-437`|`Kind::kClick` 在 `mouse.release(MOUSE_LEFT)` 之后未复检 `hidReady()`，释放包通知失败时仍返回 `ok`|
|t0061_code_f0002|minor|圈复杂度标准（CC ≥ 15 且净增分支）|`src/firmware/hid_bridge/hid_bridge.ino:331-460`|`runInputCommand` 近似圈复杂度约 46，本 task 在 `Kind::kClick` 净增 3 处分支|

### t0061_code_f0001 - `Kind::kClick` 未在 `mouse.release(MOUSE_LEFT)` 后复检 `hidReady()`

- 严重度：minor
- 锚点：行为缺陷——在 `ble_rel` 路径执行 `click` 时，若按下与 90ms 保持阶段均成功但末尾抬起报告 `mouse.release(MOUSE_LEFT)` 发生瞬时 BLE `notify()` 失败，固件不调用 `releaseAll()` 且仍向客户端回复 `ok`
- 位置：`src/firmware/hid_bridge/hid_bridge.ino:427-437`（对比 `Kind::kTap` 位于 `src/firmware/hid_bridge/hid_bridge.ino:354-361`、`BleHid::send` 位于 `src/firmware/hid_bridge/ble_hid.h:379-387`）
- 问题：`Kind::kTap` 在 `mouse.releaseAtPosition()` 之后执行 `if (!connected || !hidReady()) { releaseAll(); return gestureError(); }`，可捕获释放报告发送失败导致 `armedEpoch_` 归零的情形；而本 task 改写的 `Kind::kClick` 仅在 `mouse.release(MOUSE_LEFT)` 之前检查 `!connected || !hidReady()`，释放之后无条件 `return "ok"`。当连接仍存活但抬起包发生瞬时 BLE 通知失败时，`BleHid::send()` 会将 `armedEpoch_` 置 0 使 `hidReady()` 变假，但调用方仍收到 `ok`，需等到后续 `loop()` 的 `flushSessionRelease()` 才触发中性报告恢复（若连接已断开，外层 `processGattControlFrames` 第 837–844 行仍会兜底拦截回包并调用 `releaseAll()`，因此定为 `minor`）。
- 建议：在 `src/firmware/hid_bridge/hid_bridge.ino:435` 的 `mouse.release(MOUSE_LEFT);` 后增加 `if (!hidReady()) { releaseAll(); return gestureError(); }`，与 `Kind::kTap` 保持一致的释放后校验语义。

### t0061_code_f0002 - `runInputCommand` 圈复杂度超 15 且本 task 继续新增分支

- 严重度：minor
- 锚点：圈复杂度标准（函数近似 McCabe CC ≥ 15 且本 task 在该函数内净增分支）
- 位置：`src/firmware/hid_bridge/hid_bridge.ino:331-460`（`runInputCommand`，本 task 改动第 351–362、427–437 行）
- 问题：`runInputCommand` 在多个 `switch` 分支（`kTap`/`kHold`/`kSwipe`/`kClick`/`kMove`/`kFlick`）中内联了多行控制流与循环逻辑，不属纯单行转发表；手算近似 McCabe 圈复杂度约 46，且本 task 在 `Kind::kClick` 净增 `if (!controlConnected())` 与 `if (!connected || !hidReady())`（+3 复杂度）。
- 建议：后续可参照既有 `executeRelativeHome`/`executeRelativeMove`/`executeRelativeFlick` 的模式，将 `kTap`/`kHold`/`kSwipe`/`kClick` 拆分为独立静态辅助函数，使 `runInputCommand` 退化为纯分发入口。

## 结论

- 本轮新发现：2 条（critical 0、important 0、minor 2）
- 7 视角扫描确认：安全审视（无新增外部输入/鉴权/密钥面，`keyboard=false`/`path_guard=true` 未变）、实现正确性（`t0061_code_f0001`）、契约与 Breaking（`protocol.h` 新增 `aiou::kTapHoldMs = 90` 及编译期 `static_assert`，无线协议/状态 JSON/既有 `hold` 650ms 与 `swipe` 未破坏）、性能与资源（单次点击保持 +50ms 符合 spec 预期，10ms 切片轮询远低于 8000ms WDT 与 10000ms 空闲超时，flash 7% / RAM 24%）、架构与可维护性（`t0061_code_f0002` 与下方文件规模提示）、健壮性与可观测（`waitWhileControlling` 与 `releaseAll()` 在 `reset`/断连/热切换路径均立即中止释放）、文档与规格一致性（`docs/blueprint/architecture.md` 与 `docs/specs/standalone_voice_assistant.md` 同步准确，`src/firmware/hid_bridge/README.md` 无冲突旧描述）。
- 未进表的提示：
    - 文件过大（按降级规则不进 finding 表；`src/firmware/hid_bridge/build/` 为生成产物已排除）：`src/firmware/hid_bridge/hid_bridge.ino` 946 行（本 task 净增 11 行，超过实现源码 800 行阈值）；`src/firmware/hid_bridge/protocol.h` 451 行（本 task 净增 4 行，超过实现源码 400 行阈值）；`tests/unit/hid_session/session_cases.cpp` 1574 行（本 task 净增 244 行，超过测试源码 1200 行阈值）。
    - 可移植性微注：`src/firmware/hid_bridge/protocol.h:22` 使用 `<cstdint>` 后写作未限定名 `uint32_t`，而同文件其余类型均使用 `std::size_t`；当前 macOS Clang/GCC 与 ESP-IDF 工具链均通过，建议后续顺手统一为 `std::uint32_t`。
- 总体判断：实现严格落在 spec 范围内，三条单次点击路径的 90ms 按下保持时长及急停/断连/路径热切换即时中断释放均真实落地并通过独立复验，无 critical/important 阻塞项，判定 PASS。
- 系统性 follow-up：当前待办列表无同类任务；建议非阻塞 follow-up「拆分固件主入口与 HID 会话测试长文件」（slug 建议：`firmware_sketch_and_session_tests_split`，非阻塞）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。核查 `src/firmware/hid_bridge/protocol.h:22-24` 定义 `aiou::kTapHoldMs = 90` 及 `80..100ms`（`<500ms`）`static_assert`，`src/firmware/hid_bridge/hid_bridge.ino:351-362,427-437` 让 `usb_abs`/`ble_abs` 的 `tap` 与 `ble_rel` 的 `click` 共用 `waitWhileControlling(aiou::kTapHoldMs)` 并在 `reset`/断连/路径热切换时立即 `releaseAll()` 返回 `err gesture interrupted`/`err disconnected`，独立运行 `pytest tests/unit/test_firmware_*.py tests/unit/test_hid_session_firmware.py -q`（294 passed）确认三条路径时长与中断语义均通过。
- AC-0002：TICK-VALID，re_verified。独立复跑宿主侧全部固件单测（294 passed），并以只读临时目录执行与 `src/firmware/build.sh` 等价的 ESP32-S3 离线编译与模型打包（`arduino-cli compile` + `scripts/pack_wake_models.py`）成功产出 `hid_bridge.ino.bin`/`hid_bridge.ino.merged.bin`/`srmodels.bin`（flash 1212604 bytes 7%，RAM 80956 bytes 24%），同时反汇编校验 `build/unified/hid_bridge.ino.elf` 的 `runInputCommand` 两处调用均传入 `movi.n a10, 90` 至 `waitWhileControlling`，二进制字符串与源码 `hid_bridge.ino:266-267` 均保持 `"path_guard":true` 与 `"keyboard":false`。

coverage = 2 / 2

verdict: PASS

## Round 2 (2026-12-08T04:11:50+08:00)

reviewed_scope: 99ddfffedd64bc90

### 前轮 Finding 复核

|id|前轮严重度|复核结论|证据|
|---|---|---|---|
|t0061_code_f0001|minor|已消除|`src/firmware/hid_bridge/hid_bridge.ino:344-354` 的 `executeRelativeClick()` 已调整为先执行 `mouse.release(MOUSE_LEFT)` 再校验 \`if (!connected|
|t0061_code_f0002|minor|已消除|`src/firmware/hid_bridge/hid_bridge.ino:331-354,376-377,442-443` 已将 `Kind::kTap` 与 `Kind::kClick` 拆分为 `executeSingleTap()`（CC = 5）与 `executeRelativeClick()`（CC = 4），`runInputCommand` 两分支均退化为单行转发，相对 `diff_anchor` 圈复杂度净减 4|

### 本轮新发现

无（0 条）。

### 结论

- 前轮 finding 复核：`t0061_code_f0001` 已消除；`t0061_code_f0002` 已消除；Round 1 可移植性微注（`protocol.h:22` `std::uint32_t`）亦已对齐。
- 本轮新发现：0 条（critical 0、important 0、minor 0）。
- 7 视角复扫确认：安全（`keyboard=false`/`path_guard=true` 未变）、正确性（`executeSingleTap`/`executeRelativeClick` 在正常/急停/断连/路径热切换与释放期通知失败路径状态一致且幂等释放）、契约与 Breaking（无破坏）、性能与资源（flash 1212740 bytes 7%、RAM 80956 bytes 24%）、架构与可维护性（单次点击辅助函数圈复杂度分别为 5 与 4，`runInputCommand` 净降复杂度）、健壮性与可观测（无吞错）、文档与规格一致性（`architecture.md` 与 `standalone_voice_assistant.md` 同步完整）。
- 未进表的提示：文件过大提示沿用降级规则不进表（`src/firmware/hid_bridge/build/` 为生成产物已排除）——`src/firmware/hid_bridge/hid_bridge.ino` 952 行（净增 17 行，>800）、`src/firmware/hid_bridge/protocol.h` 451 行（净增 4 行，>400）、`tests/unit/hid_session/session_cases.cpp` 1577 行（净增 247 行，>1200）。
- 总体判断：Round 1 全部 finding 与微注均已在代码中彻底消除，未引入新缺陷，两条 AC 均通过独立复验，判定 PASS。
- 系统性 follow-up：同 Round 1，建议非阻塞 follow-up「拆分固件主入口与 HID 会话测试长文件」（slug 建议：`firmware_sketch_and_session_tests_split`，非阻塞）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。核查 `src/firmware/hid_bridge/protocol.h:22-24` 定义 `constexpr std::uint32_t kTapHoldMs = 90` 及 `80..100ms`（`<500ms`）`static_assert`，`src/firmware/hid_bridge/hid_bridge.ino:331-354,376-377,442-443` 经 `executeSingleTap()` 与 `executeRelativeClick()` 统一三路径按下保持 `90ms` 并在 `reset`/断连/路径热切换或释放后 `!hidReady()` 时立即 `releaseAll()` 返回明确错误；独立复跑 `pytest tests/unit/test_firmware_*.py tests/unit/test_hid_session_firmware.py -q`（294 passed）通过。
- AC-0002：TICK-VALID，re_verified。独立复跑宿主侧全部固件单测（294 passed），并以只读临时目录独立复跑 ESP32-S3 离线编译与模型打包（`arduino-cli compile` + `scripts/pack_wake_models.py`）成功产出有效镜像（flash 1212740 bytes 7%，RAM 80956 bytes 24%），同时反汇编校验 `build/unified/hid_bridge.ino.elf` 的 `executeSingleTap` 与 `executeRelativeClick` 均传入 `movi.n a10, 90` 至 `waitWhileControlling`，镜像字符串与源码 `hid_bridge.ino:266-267` 均保持 `"path_guard":true` 与 `"keyboard":false`。

coverage = 2 / 2

verdict: PASS
