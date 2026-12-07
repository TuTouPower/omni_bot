---
pid: "p046"
slug: "tts_reply_invisible_and_unstoppable"
status: "closed"
resolution: "resolved"
reason: "将终态语音播报延后至 TaskRecord 落盘与 recordVersion 刷新之后执行，新增 SPEAKING 会话阶段并在跨应用边缘悬浮胶囊与欧宝主页提供随时可点击的停止播报入口及自动化回归单测。"
fix_ref: "main"
---
# p046 AI 语音播报回复期间 App 聊天流未及时展示消息且缺少悬浮窗终止播报入口

- 现象：当 AI 通过语音播报回答消息时，（1）欧宝 App 内的聊天流在播报期间不会及时显示该条回复消息（或与播报状态脱节）；（2）屏幕上没有悬浮窗（也没有可点击的停止播报入口），用户无法在 AI 说话中途随时打断或终止语音播报。
- 影响：日常对话、任务结果播报、长文本总结等所有触发 TTS 语音回复的场景均受影响；AI 输出较长回复时，用户既无法在 App 内同步阅读文字内容，也无法在任意界面通过悬浮窗一键终止播报。
- 根因：
    1. **消息持久化与 UI 刷新时序滞后于语音播报**：`LocalAgentRuntime.run()` 在返回前先触发 `feedback.onFinished(...)`（经 `FilteredVoiceFeedback` 调用 `SpeechCoordinator` 播报），而 `LocalAgentController.runGoalBlocking()` 写入 `TaskRecord` 以及 `StandaloneAgentHost.runManagedGoal()` 递增 `recordVersionFlow` 通知 `MainActivity` 刷新聊天流，均发生在 `runtime().run()` 返回之后；导致播报进行期间 App 聊天流尚未收到最终回复记录（同类位点：`STATUS_ASK_USER` 与 `STATUS_BLOCKED_*` 终态播报与落盘同处该链路）。
    2. **缺少播报态（`SPEAKING`）生命周期与悬浮窗打断控制**：`CapsulePhase` 仅定义 `HIDDEN / RUNNING / ASKING / STOPPED / HANDOFF`，未建模语音播报阶段；任务 `STATUS_FINISHED` 进入 `StandaloneAgentHost.applyTerminalSessionState()` 的 `else` 分支后立即重置为 `CapsulePhase.HIDDEN`，即使 TTS 仍在发声，边缘悬浮胶囊（`EdgeCapsuleOverlay`）也会立即隐藏且无「停止播报」按钮；同时 `EdgeCapsuleOverlay` 当前按 `!inMainApp && phase != HIDDEN` 显隐，App 前台期间也未提供对应的播报中停止按钮（同类位点：App 内聊天底栏/顶部状态栏与悬浮胶囊两处均缺少 TTS 播放态打断入口）。
- 测试缺口：现有 `LocalAgentRuntimeTest`、`TaskNotebookUiTest` 与 `EdgeCapsuleOverlay` 相关单测均未覆盖「TTS 播报中聊天流先落盘展示」以及「播报期间悬浮窗/界面呈现停止播报入口并可打断 `SpeechCoordinator`」的时序与交互验证；后续修复需补充状态机、UI 渲染与播报打断单测。
- 线索：用户 2026-12-07 真机使用反馈；相关位点位于 `src/app/src/main/java/com/aiou/agent/agent/local_agent_controller.kt`、`standalone_agent_host.kt`、`live_session_state.kt` 与 `src/app/src/main/java/com/aiou/agent/service/edge_capsule_overlay.kt`。
- 处理：main；resolution=resolved；reason=将终态语音播报延后至 TaskRecord 落盘与 recordVersion 刷新之后执行，新增 SPEAKING 会话阶段并在跨应用边缘悬浮胶囊与欧宝主页提供随时可点击的停止播报入口及自动化回归单测。
