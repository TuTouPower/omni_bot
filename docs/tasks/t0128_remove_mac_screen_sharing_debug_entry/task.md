# Task spec

## 背景

- 来源：用户口述（2026-12-08）
- 内容：最终产品是脱离电脑、手机全自承载的独立助手。App「设置 → 开发调试 → 电脑画面共享与硬急停」中的 Mac 画面共享链路对最终产品无用，应移除；开发期事后排查由 `t0122`「手机 App 本地留存近期运行日志与截图」承接。硬急停是安全能力，必须保留并继续在任务运行红色急停栏与通知「急停释放」中可用，不随 Mac 共享一起移除。
- 现状：手机 App 通过 `AiOuAccessibilityService.startSharing` 向 Mac 的 `screen_receiver.py` 推送 HTTPS 截图帧，`AgentSettingsActivity` 的「开发调试」弹窗提供「电脑画面共享与硬急停」入口；`tests/e2e/e2e_agent.py` / `run_regression.py` 的 Mac 画面来源依赖该链路。
- 非范围：不修改 BLE HID、无障碍看屏、语音、模型与 OTA 行为；不改变硬急停的中止与释放语义。
- 影响：移除后 Mac 侧 e2e 画面来源需改为 ADB 截图或明确退役；需同步 `docs/blueprint/architecture.md`、`testing.md`、`README.md` 与 `t0122` 的替代关系。
