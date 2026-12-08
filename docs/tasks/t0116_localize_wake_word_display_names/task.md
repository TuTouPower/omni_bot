# Task spec

## 背景

- 现象：App 在设置页（离线唤醒词二级页、下拉框、外设状态文本、行摘要）、对话页欢迎语与语音来源标签及四项体检详情中，直接把固件 `wake_list` 返回的英文/拼音 ID（如 `nihaoxiaozhi`、`haixiaoou`、`xiaoyutongxue`）原样显示给用户，而不是显示中文或可读名称。
- 影响：所有读取并展示 `PeripheralStatusSnapshot.wakeWords` / `activeWakeWord` 与 `TaskRecord.wakeWord` 的界面位置（`SettingsUiBuilder.renderWakeWordsPage`、`AgentSettingsActivity`、`ChatStreamRenderer`、`ReadinessDiagnostics`）均出现拼音唤醒词，用户难以辨认「嗨小欧」「你好小智」「小宇同学」等唤醒词。
- 根因：UI 展示层与蓝牙协议字段耦合，直接把固件内部 `word-id` 当作界面显示文案；缺少从 [src/firmware/hid_bridge/README.md](../../src/firmware/hid_bridge/README.md#L71) 13 词契约到中文展示名的集中映射，已扫全部调用点。协议下发仍须保持向固件 `wake_set <word-id>` 传入原始 ID。
- 测试缺口：现有 `StandaloneStandbyUiTest` 直接断言外设状态栏包含原始拼音 `"nihaoxiaozhi"` / `"sophia"`，缺少对设置页、对话页与体检详情统一显示中文名称同时仍按底层 ID 发送 `wake_set` 的测试。
- 线索：魅族 20 真机实测截图 `.scratch/meizu_wakelist.png` 显示 `nihaoxiaozhi`、`xiaoyutongxue`、`haixiaoou` 等原始拼音 ID
