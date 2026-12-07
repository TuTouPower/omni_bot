---
pid: "p047"
slug: "voice_input_crash_without_mic"
status: "closed"
resolution: "resolved"
reason: "隔离外部 UI 语音监听与内部任务状态回调根治 runSpokenGoal 自递归闪退，补充外设麦克风静音全零帧检测、手动收音超时提示与线程异常兜底；StandaloneRuntimeWiringTest 与 VoiceDialogCoordinatorTest 全绿"
fix_ref: "main"
---
# p047 语音输入触发后闪退无提示（实测命中回调自递归 StackOverflowError）及外设麦克风故障提示缺失

- 现象：用户在魅族 20 上点击 App 内语音输入按钮后，App 在无任何提示的情况下直接闪退退出（用户侧表现为外设麦克风故障或未正常收音时点击语音输入直接退出 App）。
- 影响：所有经由语音通道触发的任务执行（包括 App 内手动点语音输入与 ESP32 语音唤醒触发）均会必现崩溃；外设麦克风未连接、静音/损坏或收音异常时也缺少面向用户的明确兜底提示。
- 根因：
    1. **已验证直接致崩根因（必现 `StackOverflowError`）**：`StandaloneAgentHost.runSpokenGoal()`（`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:730`）构造闭包 `statusCb = { msg -> voiceStatusListener?.invoke(msg) }` 并作为 `onStatus` 传给 `runManagedGoal()` → `executeConfiguredGoal()` → `ensureVoiceRuntime(appContext, store, onStatus)`；而 `ensureVoiceRuntime()`（第 706 行）执行 `if (onStatus != null) voiceStatusListener = onStatus`，把全局 `voiceStatusListener` 覆盖成 `statusCb` 自身。随后任意状态回调触发时形成 `statusCb -> voiceStatusListener -> statusCb` 无限自递归，在 `aiou-voice-task` 线程抛出 `java.lang.StackOverflowError` 导致进程直接闪退（2026-12-07 19:29:48 与 19:29:57 魅族 20 `logcat -b crash` 两次现场日志完全一致）。同类位点扫描：`StandaloneAgentHost` 中仅 `runSpokenGoal` 经 `voiceStatusListener` 转发闭包再回传 `ensureVoiceRuntime`；但 `ensureVoiceRuntime` 无条件覆写外部传入 `onStatus` 的设计存在潜在重入隐患，需由 `runSpokenGoal` 透传原监听快照或区分外部 UI 监听与内部任务状态回调。
    2. **外设麦克风故障/静音场景容错与提示缺口**：当前 `MainActivity.handleManualVoiceWakeClick()` 仅在 BLE 外设未连接时拦截提示；若 BLE 已连但外设麦克风硬件损坏、未接通、全零静音帧或收音超时，需在音频采集与语音识别链路中显式检测并向界面弹出清晰可理解的错误提示，同时防止工作线程未捕获异常直接杀进程。
- 测试缺口：现有单元测试未覆盖「`ensureVoiceRuntime` 已注册 `voiceStatusListener` 后经 `runSpokenGoal` 触发语音任务并回调状态」的完整链路，也未覆盖「外设麦克风无音频/全零帧/收音异常时安全提示且不崩溃」的场景；后续修复须在 `StandaloneAgentHost` 与 `VoiceDialogCoordinator` 单测中补齐回归用例。
- 线索：2026-12-07 19:29:48 & 19:29:57 魅族 20 现场崩溃堆栈（`FATAL EXCEPTION: aiou-voice-task`, `java.lang.StackOverflowError` at `StandaloneAgentHost$runSpokenGoal$statusCb$1.invoke(standalone_agent_host.kt:730)`）；涉及 `src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt`、`src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt`、`src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt`。
- 处理：main；resolution=resolved；reason=隔离外部 UI 语音监听与内部任务状态回调根治 runSpokenGoal 自递归闪退，补充外设麦克风静音全零帧检测、手动收音超时提示与线程异常兜底；StandaloneRuntimeWiringTest 与 VoiceDialogCoordinatorTest 全绿
