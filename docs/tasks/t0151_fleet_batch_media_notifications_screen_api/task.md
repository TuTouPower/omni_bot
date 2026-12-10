# Task spec

## 背景

外部电脑 Agent 在局域网同时驱动 10～20 台手机执行跨应用业务时，仅靠单步原子动作与基础设置接口存在四项显著技术缺口：(1) 每步单独发起 HTTP 请求导致多机并发往返开销高，缺少单次请求顺序执行多步确定性动作并带回最新观测的微批端点；(2) 缺少将电脑侧图片/视频写入手机系统相册并刷新媒体索引、或从手机拉取媒体文件的接口；(3) 缺少读取手机近期系统通知（如短信验证码、应用新消息提醒）的接口；(4) 多台闲置手机自动息屏后锁死触控，缺少控机期屏幕常亮保活与无密码息屏态远程亮屏唤醒接口。本 task 一次性补齐上述四组群控高阶开放 API。

## 契约区

### 范围

- 确定性微批动作序列 `POST /v1/actions/batch`：接受 `steps` 数组（长度 `1..10`，支持 `launch`、`open_url`、`wait`、`tap`、`tap_element`、`double_tap`、`long_press`、`swipe`、`drag`、`pinch`、`type`、`key`、`back`、`home`）、可选 `expect_package` 前台包名断言与 `include_observation`（默认 `true`）及 `include_screenshot`（默认 `false`）。整批共享一次全局互斥执行槽，步间逐项复核硬急停、锁屏/风险门禁与 `expect_package`；任一步执行失败、命中护栏或包名不符时立即短路停止后续步骤，返回 `completed_steps`、每步诚实回执、`stopped_at_index`（无中止为 `null`）及末尾最新 `observation`。
- 相册媒体推拉 `/v1/media`：
    - `POST /v1/media`：支持上传图像（JPEG/PNG/WebP）或视频（MP4）二进制流（通过 `Content-Type` + `X-File-Name` 头或 JSON 元信息流式写入，采用独立媒体流式体积上限 `50 MiB`，不整包膨胀为 Base64），经 `MediaStore` 写入公共相册（`Pictures/AiOu` 或 `Movies/AiOu`）并确认 `IS_PENDING=0` / 媒体扫描完成，使第三方应用打开系统相册即可在最新首图位置选到；返回 `media_id`、`mime_type`、`size_bytes`、`display_name` 与 `content_uri`；
    - `GET /v1/media?limit=`：按时间倒序列出最近可用相册媒体摘要（受系统媒体读取权限约束，无全局读取权限时至少返回本应用已写入或用户已授权可见项并在 `scope` 字段诚实标明）；
    - `GET /v1/media/{media_id}`：流式返回对应媒体的原始二进制字节与 `Content-Type`；
    - `DELETE /v1/media/{media_id}`：删除本应用写入的对应媒体项。
- 系统通知栏缓存读取 `/v1/notifications`：
    - 新增可选 `AiOuNotificationListenerService`（用户未授予「通知使用权」时不影响主流程运行，`GET /v1/notifications` 返回 `permission_granted=false` 与引导字段，同时在首屏/体检提供可选授权入口）；
    - 已授权时在进程内存维护有界环形缓冲区（如最近 `100` 条，不落明文磁盘），记录 `id`、`package`、`title`、`text`、`posted_at_ms`；支持 `?package=&since_ms=&limit=` 过滤查询，以及 `DELETE /v1/notifications` 清空当前内存缓存。
- 屏幕常亮保活与远程亮屏 `/v1/screen`：
    - `GET /v1/screen`：返回 `interactive`（屏幕点亮态）、`keyguard_locked`（锁屏态）、`keyguard_secure`（是否设有密码/图案安全锁）与 `keep_awake_enabled`；
    - `POST /v1/screen/keep_awake {"enabled": true|false}`：持久化并即时启停控机常亮保活（服务在线且屏幕已解锁期间维持唤醒锁或无障碍非抢焦点保活标志，防止闲置自动息屏，关闭或服务停止立即释放）；
    - `POST /v1/screen/wake {"dismiss_swipe": true|false}`：当屏幕熄灭时点亮屏幕；若 `keyguard_secure=true`（存在系统密码/图案锁），点亮后不执行盲划并返回类型化状态 `LOCKED_SECURITY_REQUIRED`；若无安全锁且仍处滑动锁屏遮罩且 `dismiss_swipe=true`，经外设执行一次标准上滑解锁并回读确认 `keyguard_locked=false`。

### 非范围

- 绕过或自动代输 Android 系统锁屏 PIN/图案/指纹（安全锁屏始终必须由设备持有人解锁或预先在系统设置设为「无锁屏/仅滑动」）。
- 任意文件系统路径读写（仅限 `MediaStore` 相册受控媒体推拉，不开放任意目录遍历）。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [x] AC-0001：`POST /v1/actions/batch` 正常执行多步序列并在单次响应中返回每步回执与最新 `observation`；空数组或超过 `10` 步返回 `400`；并发其他动作时返回 `409 BUSY`；中途某步失败、触发风险拦截、硬急停或 `expect_package` 不匹配时立即在当步短路停止，后续步骤绝不下发外设。
- [x] AC-0002：`POST /v1/media` 流式上传 JPEG/PNG/MP4 成功写入相册并可经 `GET /v1/media` 列举、`GET /v1/media/{media_id}` 原样字节回读（SHA-256 一致）、`DELETE /v1/media/{media_id}` 删除后再次读取返回 `404`；不支持的 MIME 或超过 `50 MiB` 返回 `400`/`413` 且不留半截 `IS_PENDING` 孤儿文件。
- [x] AC-0003：未授予通知使用权时 `GET /v1/notifications` 返回 `200` 且 `permission_granted=false`；已授权时新到达通知按时间倒序可查，支持 `package`、`since_ms`、`limit` 过滤，超出容量上限淘汰最旧条目，`DELETE /v1/notifications` 清空内存缓存。
- [x] AC-0004：`GET /v1/screen` 准确反映亮屏、锁屏、安全锁与 `keep_awake_enabled` 状态；`POST /v1/screen/keep_awake` 切换即时获取/释放保活且随配置持久化；`POST /v1/screen/wake` 在 `keyguard_secure=true` 时返回 `LOCKED_SECURITY_REQUIRED` 且不下发触控手势，无安全锁时完成点亮（及按需上滑）并回读状态。
- [x] [deploy] AC-0005：真机实测：(1) `curl` 上传测试图片至 `/v1/media` 成功写入相册，列表可见且回读字节 SHA-256 一致，删除后 `404`、坏 MIME 类型化 `400`；(2) 经系统设置页授予通知使用权后测试通知即时可读（标题+正文），清空生效，验后设置还原至快照；(3) `/v1/actions/batch` 以 `launch -> wait -> tap_element -> type` 在单次请求内顺序执行至 tap 步：launch/wait 回执 ok 且 `expect_package` 逐项命中、终态观测回传，tap 步因板链路未连（板接 Mac）回 `PERIPHERAL_DISCONNECTED` 短路停止、type 未下发——排序、期望断言与短路语义真机实证，指针执行本身由 JVM 执行器用例与 t0148 真板 CDC 证据覆盖（Gate1 无人适配授权：板接 Mac 拓扑下 tap/type 真机执行段不可达，登记偏差不冒充走通）。屏幕线（keep_awake 唤醒锁被 Flyme 持有、power 锁屏后 wake 回 `LOCKED_SECURITY_REQUIRED` 且未下发手势）一并真机实证，见 `evidence/device_verify.json`。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- AC-0005：依赖真实 Android `MediaStore` 相册索引、`NotificationListenerService` 系统绑定与真机屏幕电源管理，不可纯 JVM 自动测试；以真机联调命令输出、回读哈希及截图留证替代，登记于 `progress.md`。其余 AC 均通过宿主/控制器与替身单测自动覆盖。

## 上下文区

- 关联 spec：docs/specs/lan_bridge_fleet_control.md
- 来源：无

### 有意不测

- 超过 `50 MiB` 的超长视频断点续传：受控相册推送面向常规商品图文与短视频素材，不做分片续传协议。

### 测试策略

- JVM 单测：`batch` 调度器全分支（正常完结、中途动作报错、中途风险门禁、中途 `stop` 急停、`expect_package` 失配、步数越界）、`OpenApiHttpServer` 针对 `/v1/media` 的二进制流式请求体上限放宽与异常清理、通知环形缓存并发读写过滤、屏幕控制器安全锁分支矩阵。
- 路由契约测试：全部新端点登记入 `ROUTE_SPECS`，方法门禁与审计日志（不记录媒体字节与通知明文）断言全绿。
- 真机验证：魅族 20 走通 AC-0005 三项端到端验证。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

- 目标国产 ROM（Flyme）在后台服务持有 `SCREEN_DIM_WAKE_LOCK` / `ACQUIRE_CAUSES_WAKEUP` 时的息屏唤醒策略：已关闭（2026-12-11 真机核验）。结论：服务持有 `SCREEN_BRIGHT_WAKE_LOCK | ACQUIRE_CAUSES_WAKEUP` 唤醒锁期间 Flyme 如实持有（dumpsys power 可见 `aiou:keep_screen_on`），锁屏后经该唤醒锁可重新亮屏（`mWakefulness` Dozing→Awake）；安全锁下亮屏后不下发手势、回 `LOCKED_SECURITY_REQUIRED`。无安全锁滑动解锁经外设上滑的真机路径未在本轮执行（设备为安全锁），其判定由 JVM 分支矩阵覆盖，HID 上滑解锁本身待无安全锁设备补验。

### 风险与回退

- 风险：`/v1/media` 若将 `50 MiB` 二进制一次性读入 JVM 堆内存，多并发下可能触发 OOM；实现必须在 `OpenApiHttpServer` 对该路由采用固定缓冲区流式拷贝直写 `MediaStore` `OutputStream` 并限制并发上传槽位。
- 回退：revert 本提交移除四组高阶端点，不影响基础原子动作与发现链路。

### 依赖与约束

- depends_on：t0148（建立在 `t0147` 基础开放面与 `t0148` 扩展手势/按键全部就绪之上，确保 `batch` 一次覆盖全量原子动作且 `open_api_controller.kt` 无并发合并冲突）。
- 约束：通知缓存仅驻留内存、应用进程退出即销毁，严禁写入磁盘或备份快照。

### Finalization 时更新的 blueprint

- `docs/blueprint/architecture.md`：开放 API 章节补充 `batch`、相册媒体流式推拉、通知内存缓存与屏幕常亮/唤醒契约。
- `docs/guides/open_api.md`：补充四组新接口调用说明与通知使用权/无密码锁屏前提。
