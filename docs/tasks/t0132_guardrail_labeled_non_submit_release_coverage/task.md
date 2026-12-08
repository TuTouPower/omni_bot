# Task spec

## 背景

- 来源：`t0123` 遗留 finding `t0123_test_f0008`（非阻断 minor）。
- 内容：`ActionGuardrailStateTest` 现有焦点切换用例中的 `Tap(500,150)` 未命中任何可点击控件，被 `recordTapExecuted` 归类为 post-type 图标点按并写入 `lastSubmittedTarget`，导致 `reconcileUncommittedTypeAttempt` 的 `switchedToNonSubmitPath` 保持 false；当前放行实际来自 `verifyTextBeforeSend` 的 `typeTextLanded` 早退，无法判别「失败 `Type` 已落地 + 改点带标签非提交列表项后再提交」的真实路径。需要补一条点选带文字非提交控件（如「北京站」）并断言不再触发 `STATUS_BLOCKED_DECISION` 的门禁用例，同时覆盖未落地时改点列表项的核销分支，防止 `!typeTextLanded` 门槛被静默删除。
