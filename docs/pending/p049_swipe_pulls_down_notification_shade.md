---
pid: "p049"
slug: "swipe_pulls_down_notification_shade"
status: "closed"
resolution: "resolved"
reason: "对齐 VlmRequestBuilder 与 ActionParser 滑动起手坐标契约、支持多别名与方向滑动、增加状态栏起手保护并拒绝缺失坐标归零；VlmProtocolTest 全绿"
fix_ref: "main"
---
# p049 BLE_ABS 滑动操作触发左上角下拉通知栏而非屏幕中间正常滑动

- 现象：真机执行美团搜索「果茶」后，AI 试图滑动商品列表浏览更多结果，但滑动效果始终像人手从屏幕左上角下拉一样，直接把系统通知栏/半锁屏界面拉了下来，无法在屏幕中间正常滚动页面。
- 影响：所有需要纵向或横向滑动浏览页面的端侧 Agent 任务（商品列表、信息流、聊天记录翻页、订单列表等）均失效，且反复把系统通知栏拉下阻塞后续步骤。
- 根因：
    1. **系统提示词字段名与 `ActionParser` 解析字段名不一致（直接致命根因）**：`VlmRequestBuilder.BASE_SYSTEM_PROMPT`（`src/app/src/main/java/com/aiou/agent/agent/vlm_protocol.kt:68`）给出的 action JSON 模板字段为 `"x":0,"y":0,"x2":0,"y2":0`（未定义 `x1/y1`）；而 `ActionParser.parseAction()`（同文件第 359–363 行）解析 `"swipe"` 时仅读取 `"x1"` 与 `"y1"`，且 `coord(json, key)` 在字段缺失时静默默认返回 `0`。导致模型按提示词输出 `{"type":"swipe","x":500,"y":720,"x2":500,"y2":360}` 时，实际被解析为 `Swipe(0, 0 -> 500, 360)`——精准从屏幕最左上角 `(0, 0)` 状态栏位置向下拖到屏幕中部，每次都把 Flyme 左侧通知栏拉下来（2026-12-07 19:33:07 / 19:34:15 / 19:34:36 魅族 20 logcat 连续命中 `PhoneStatusBarView.onTouchEvent -> NotificationPanelViewController.onTrackingStarted`）。
    2. **同类位点与健壮性缺口**：`ActionParser.coord()` 对缺失坐标静默回落 `0`（同样影响 `tap`、`long_press`、`swipe` 若模型输出字段别名如 `start_x/from_x` 或 `direction` 时误点/误滑左上角 `(0,0)`）；同时未提供高层语义滚动动作（如 `scroll(direction="up|down|left|right")`）与起手坐标安全区保护（防止常规翻页起手落入 `y < 80` 顶部状态栏区）。
- 测试缺口：现有 `VlmProtocolTest` 仅测试了标准 `x1/y1/x2/y2` 输入，未校验系统提示词示例 schema 与 `ActionParser` 解析契约的一致性，也未覆盖模型按提示词输出 `x/y/x2/y2`、`start_x/end_x`、`direction` 或缺坐标字段时的解析行为；后续修复需补充契约对齐、多别名/方向滚动解析与缺失坐标拒绝单测。
- 线索：2026-12-07 19:33~19:34 魅族 20 实测与 logcat（`PhoneStatusBarView.onTouchEvent` / `NotificationPanelView`）；代码位点位于 `src/app/src/main/java/com/aiou/agent/agent/vlm_protocol.kt:68,359-363,410`。
- 处理：main；resolution=resolved；reason=对齐 VlmRequestBuilder 与 ActionParser 滑动起手坐标契约、支持多别名与方向滑动、增加状态栏起手保护并拒绝缺失坐标归零；VlmProtocolTest 全绿
