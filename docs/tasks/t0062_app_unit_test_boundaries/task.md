# Task spec

## 背景

- 来源：t005 遗留（`t005_test_f001`、`t005_test_f002`）

- 内容：在 `FrameThrottlePolicyTest` 补充 `forceSend = true` 与 `channelTolerance`（diff=6/7）边界测试；在 `SharingStatusFormatterTest` 将 `failure.detail` 改为精确相等断言并补充 `lastSuccessTime = null` 用例。Round 1 已 PASS，为不引入新改测范围留作后续单测加固。

- 迁移来源：原 p001
