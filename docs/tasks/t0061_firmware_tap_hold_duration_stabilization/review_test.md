# Task review t061（reviewer_focus: 测试）

- task：`t061_firmware_tap_hold_duration_stabilization`
- spec：`docs/tasks/t061_firmware_tap_hold_duration_stabilization/task.md`
- diff_anchor：`a9a2e48fe316db0fbf1324d8f692e5352c2cf687`
- target：`git diff a9a2e48fe316db0fbf1324d8f692e5352c2cf687`
- round：1
- reviewed_at：2026-12-08T03:49:36+08:00

reviewed_scope: 63281e404918cfb4

## Findings

|id|严重度|锚点|位置|摘要|
|---|---|---|---|---|
|t0061_test_f0001|minor|AC-0001|`tests/unit/hid_session/session_cases.cpp:888-894`|`usb_abs tap` 断连中断子用例在 `checkReleased()` 前先调用了 `loop()`，未能区分当即释放与下一轮主循环兜底释放|

### t0061_test_f0001 - `usb_abs tap` 断连中断用例在校验释放前先调用了 `loop()`

- 严重度：minor
- 锚点：AC-0001（按下保持期间连接断开时立即中止并释放指针按键状态）
- 位置：`tests/unit/hid_session/session_cases.cpp:888-894`（`single_tap_and_click_hold_duration_and_interrupts` 第 3c 小节）
- 问题：在 `usb_mounted == true && usb_ready == true` 下触发 `in_mode usb_abs tap 8000 9000` 并于按下保持期执行 `BLEServer{}.disconnect(3)` 后，测试在第 893 行先调用 `loop()`，随后才在第 894 行调用 `checkReleased()`。由于 `src/firmware/hid_bridge/hid_bridge.ino:869-870` 在 `loop()` 中检测到 `controlLink != link` 时也会兜底调用 `releaseAll()`，若未来回归意外删去 `Kind::kTap` 中断路径的 `mouse.releaseAtPosition()`/`releaseAll()`，该用例仍会通过，无法锁定“命令返回前即时释放”（当前源码 `src/firmware/hid_bridge/hid_bridge.ino:356-359` 实际已在返回前释放，故无实现缺陷，对比第 1b 小节 `session_cases.cpp:712` 与第 2b 小节 `session_cases.cpp:782` 均在 `loop()` 前校验 `checkReleased()`）。
- 建议：在 `tests/unit/hid_session/session_cases.cpp:893` 的 `loop()` 之前先调用一次 `checkReleased()`，以严格区分手势中止当即释放与主循环兜底释放。

## 结论

- 改测方向复核：无。diff 未删除、注释或弱化任何既有测试断言，也未出现迁就实现的改测；`tests/unit/test_firmware_usb_touch.py:258-261` 为既有 `test_usb_touch_tap_bounds_guard_and_keyboard_rejection` 增补了 `tap1_hold_ms` / `tap2_hold_ms` 精确 `90ms`（`80..100ms`）时长断言，其余均为新增测试场景。危险模式扫描（恒真断言、删/反转 expect、注释断言、弱化断言、删测试、skip/only、静默错误、mock 误用、阈值掩盖、条件跳过弱化、程序赋值替代交互、存在即通过）全部通过，零命中；`session_cases.cpp` 中所有 `on_delay` 回调条件均配套无条件 `CHECK(<flag>)` 防止空跑假绿。
- 本轮新发现：1 条（0 critical、0 important、1 minor）
- 未进表的提示：`tests/unit/hid_session/session_cases.cpp:669-674`（`ble_abs tap` 正常路径）与 `739-744`（`ble_rel click` 正常路径）目前以 `clock_ms` 差值 `== 90` 配合 `checkReleased()` 验证保持时长，且由紧随其后的 1a–1c / 2a–2c 子用例通过 `touch_pressed` / `mouse_buttons == MOUSE_LEFT` 交叉证明按下态确在等待窗口内生效；若后续扩展，可在正常路径顺带断言 `ble_sdk::touch_reports` / `ble_sdk::mouse_reports` 的按下与抬起报告增量。
- 总体判断：无阻塞性 finding，两条 AC 均经独立复验成立，测试可信且完整覆盖协议常量、三路径时长与中途急停/热切换/断连释放，判定 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`tests/unit/test_firmware_protocol.py:66-70` 与 `src/firmware/hid_bridge/protocol.h:22-24` 锁死 `kTapHoldMs == 90`（`80..100ms` 且 `<500ms`）；`tests/unit/test_firmware_usb_touch.py:258-261` 校验 `usb_abs tap` 的 `TouchReport` 按下/抬起时间戳差为 `90ms`；`tests/unit/hid_session/session_cases.cpp:653-896` 经 `test_firmware_ble_touch.py` 及 `test_hid_session_firmware.py`（`prod`/`voice_prod`/`wifi_debug`）实跑通过，覆盖 `ble_abs` `tap`、`ble_rel` `click`、`usb_abs` `tap` 三路径的 `90ms` 时长、默认 `hold` `650ms` 无回归，以及保持期 `reset` 急停、路径热切换与断连的提前中断（`<80ms`）、错误码返回与指针释放。
- AC-0002：TICK-VALID，re_verified。独立重跑 `pytest tests/unit/test_firmware_protocol.py tests/unit/test_firmware_usb_touch.py tests/unit/test_firmware_ble_touch.py tests/unit/test_hid_session_firmware.py -v`（199 passed）及全量固件单测 `pytest tests/unit/test_firmware_*.py tests/unit/test_hid_session_firmware.py -q`（294 passed）全绿；在只读边界内核验 `src/firmware/hid_bridge/build/esp32.esp32.esp32s3/build.options.json` 与 `src/firmware/hid_bridge/build/unified/` 离线构建产物（时间戳新于 `hid_bridge.ino`/`protocol.h`，`hid_bridge.ino.bin` 1,212,752 B、`hid_bridge.ino.merged.bin` 16,777,216 B 均含有效 ESP32 魔数 `e9`，`srmodels.bin` 3,783,697 B 含 13 套 WakeNet9 模型），并经镜像字符串与 `xtensa-esp32s3-elf-objdump` 反汇编 `runInputCommand` 确认已编入两处 `movi.n a10, 90` + `waitWhileControlling` + `releaseAll` 且保持 `"keyboard":false` 与 `"path_guard":true` 契约不变。

coverage = 2 / 2

verdict: PASS

## Round 2 (2026-12-08T04:11:04+08:00)

- diff_anchor：`a9a2e48fe316db0fbf1324d8f692e5352c2cf687`
- target：`git diff a9a2e48fe316db0fbf1324d8f692e5352c2cf687`
- round：2
- reviewed_at：2026-12-08T04:11:04+08:00

reviewed_scope: 99ddfffedd64bc90

### Findings

无（本轮零新发现）。

### 结论

- 前轮 finding 复核：
    - `t0061_test_f0001`：**已消除**。`tests/unit/hid_session/session_cases.cpp:890-897`（3c 小节）现已在 `runGattCommand("in_mode usb_abs tap 8000 9000")` 返回 `"err disconnected"` 后、`loop()` 调用前立即执行 `checkReleased()`（第 895 行），并在 `loop()` 后再次复检 `checkReleased()`（第 897 行），真实锁定命令返回前即时释放且无换形式弱化；同时 3b 小节（第 872-873 行）同步补充了拔线返回后、`loop()` 前的 `CHECK(!touch_pressed)` 与 `CHECK(mouse_buttons == 0)` 断言。
- 改测方向复核：无。本轮测试改动均为强化即时释放断言，未删除、注释或弱化既有断言；生产源码提取 `executeSingleTap` / `executeRelativeClick`（`src/firmware/hid_bridge/hid_bridge.ino:331-354`）与 `std::uint32_t kTapHoldMs`（`src/firmware/hid_bridge/protocol.h:22`）均被全部 host 单测直接编译触达。危险模式扫描零命中。
- 本轮新发现：0 条
- 未进表的提示：无
- 总体判断：前轮 finding 已彻底消除，本轮零新发现，全部固件 host 单测与重新编译后的离线镜像产物均独立复验通过，判定 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。核查当前 diff 与 `tests/unit/test_firmware_protocol.py:66-70`、`tests/unit/test_firmware_usb_touch.py:258-261`、`tests/unit/hid_session/session_cases.cpp:653-899`，确认 `kTapHoldMs == 90`（`80..100ms` 且 `<500ms`）、`ble_abs tap` / `ble_rel click` / `usb_abs tap` 三路径 `90ms` 时长与默认 `hold 650ms` 无回归，以及保持期 `reset`、路径热切换与断连提前中断（`<80ms`）、错误码返回与 `loop()` 前即时释放均已由真实编译单测锁定。
- AC-0002：TICK-VALID，re_verified。针对本轮最新代码独立重跑全量固件单测 `pytest tests/unit/test_firmware_*.py tests/unit/test_hid_session_firmware.py -q`（294 passed）全绿；在只读边界内核验重新生成的 `src/firmware/hid_bridge/build/unified/` 离线构建产物（`hid_bridge.ino`/`protocol.h` 修改时间 `04:01:49`，镜像生成时间 `04:07:25–26` 严格晚于源码；`hid_bridge.ino.bin` 1,212,896 B、`hid_bridge.ino.merged.bin` 16,777,216 B 魔数 `e9`、`srmodels.bin` 3,783,697 B），并经镜像字符串与 `xtensa-esp32s3-elf-objdump` 反汇编确认 `executeSingleTap` 与 `executeRelativeClick` 均已编入 `movi.n a10, 90` + `waitWhileControlling` + `releaseAll` 且保持 `"keyboard":false` 与 `"path_guard":true` 契约不变。

coverage = 2 / 2

verdict: PASS
