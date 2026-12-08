# Task spec

## 背景

- 来源：`t056` Round 2 测试评审遗留 finding（`t056_test_f006`，minor）

- 内容：在 `tests/unit/firmware_ota_probe.cpp` 与 `tests/unit/test_firmware_ota.py` 的 `session`/`service_edges` 场景补充 3 个低风险边缘单测断言：`OtaSession::begin` 活跃态重复起始返回 `err ota already active`、未传满预期字节直接 `ota_end` 返回 `err ota incomplete`，以及 `BleOtaService::endOta` 在 `session_.verifyEnd` 失败分支触发 `closeHardwareHandle(true)` 与 `freeRing()` 资源清理。当前因 `t056` Round 2 代码与测试评审均已通过且核心 OTA 异常矩阵已完整覆盖，为避免再次改动测试代码重触发审查循环而延后随后续固件测试维护一并补齐。

- 迁移来源：原 p041
