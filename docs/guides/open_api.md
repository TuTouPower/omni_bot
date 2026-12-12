# 开放 API 使用指南（电脑控制）

欧宝可在手机端开启「电脑控制」，供同一局域网、VPN 或用户自备穿透网络中的其他 Agent 驱动手机。默认关闭；开启后所有触控仍由 ESP32-S3 外设硬件执行，App 不申请无障碍手势权限。

极简面板（standalone 极简模式主页）把设备身份、三项就绪、电脑控制开关与硬急停收敛到一屏首屏：设备名可直接编辑，三项就绪分别提供无障碍开启/一键自愈、电池优化白名单/通知权限、扫码绑板/按 RSSI 选板与内置固件蓝牙升级。该面板没有单聊对话流、端侧 VLM 配置与唤醒词入口；极简模式下 `/v1/tasks*`、`/v1/vlm-profiles*`、`/v1/wake-words*` 统一返回 `501` 与 `error_code=UNSUPPORTED_IN_MINIMAL_MODE`，录音/转录端点在极简模式照常可用，全功能模式下全部可用；`GET /v1/health` 的 `edition` 恒为 `standalone`。观测、原子动作、外设、`/v1/speech` 离线 TTS、设置与运行日志接口照常可用。

## 开启

1. 确认欧宝无障碍服务已启用且外设已连接（免口令绑板：外设配对后空口令同样可用）。
2. 打开「欧宝 → 设置 → 模型与执行 → 电脑控制」；极简面板首屏同样有「局域网电脑控制」开关。
3. 开启「电脑控制」。App 立即监听 `0.0.0.0:<端口>` 并注册 `_obot._tcp` mDNS 广播。
4. 按需修改端口（`1024..65535`，默认 `8765`）。端口变更后在弹窗内点「保存端口」。
5. 按需修改「设备名称」；也可由局域网电脑经 `PATCH /v1/device` 远程改名。

关闭开关立即停止监听并注销广播。局域网内**零鉴权**：不校验 `Authorization`，无头或任意头都放行，因此只在受控网络内开启，用完即关。

## 局域网自动发现

电脑控制开启期间手机广播 `_obot._tcp`：

- 实例名 = 设备名称（默认「机型-短尾」，如 `MyPhoneA1B2`）；
- TXT：`device_id`、`device_name`、`port`、`edition`、`link`（`usb_cdc`/`ble_gatt`/`none`）、`peripheral`（已连/已绑板硬件 ID（`AI Fei-XXXXXX`）优先，其次广播名或 MAC，未绑为 `none`）。

Mac 侧验证：

```bash
dns-sd -B _obot._tcp
curl -s http://<手机IP>:8765/v1/health
```

改名、外设插拔/链路切换或关闭电脑控制都会刷新或注销广播。跨子网组播可能被路由器拦截，此时用同网段 `/24` 并发 `GET /v1/health` 兜底探活。

## 设备身份

`GET /v1/health` 返回 `device_id`、`device_name`、`edition`、`busy` 与外设链路概要。`device_id` 首次生成后随加密快照与口令备份往返，老快照首次读取时惰性补齐。

远程改名：

```bash
curl -s -X PATCH -H "Content-Type: application/json" \
  -d '{"device_name":"#01号机"}' \
  http://<手机IP>:8765/v1/device
```

名称不能为空且不超过 32 字符；带 `device_group` 字段的请求回 400（分组已移除）。保存后立即落盘并刷新 mDNS 实例名。板子硬件 ID（`AI Fei-XXXXXX`）见 `GET /v1/peripheral` 的 `board_id` 与 `GET /v1/device` 的 `board_id` 字段，蓝牙与 USB 直连同源。

## 实时截图与基础查询

`GET /v1/screenshot` 直接返回 `image/jpeg` 原始字节，单条命令落盘：

```bash
curl -s -o screen.jpg "http://<手机IP>:8765/v1/screenshot?max_short_side=720&quality=78"
```

`max_short_side` 为 `480..1080`（缺省沿用手机当前截图短边配置），`quality` 为 `40..95`（缺省 `78`）。锁屏返回 `403 SCREENSHOT_LOCKED`，启用风险拦截时密码页和 `FLAG_SECURE` 画面返回 `403 SCREENSHOT_SECURE_BLOCKED`。系统限频或捕获失败返回 `503 SCREENSHOT_FAILED`。错误响应只含 JSON。

- `GET /v1/apps?query=微信`：已安装可启动应用名称与包名；`DEV_TEST` 模式下只返回测试靶场与许可系统界面。
- `GET /v1/readiness`：与手机端体检同源的四灯与条目（无障碍、通知保活、蓝牙外设、离线语音/大模型）；`vlm_applicable` 恒为 `true`。
- `GET /v1/device`：在身份与 `edition` 外补齐机型、Android 版本、屏幕分辨率、电量百分比与充电态，不可得字段为 `null`。
- `GET /v1/audit?limit=50`：最近审计条目，只含方法、路径、状态、来源、体积与耗时。

## 语义点击、等待与深链

```bash
curl -s -X POST -H "Content-Type: application/json" \
  -d '{"target":"@2","signature":"<content_signature>"}' http://<手机IP>:8765/v1/actions/tap_element
```

`tap_element` 按当屏结构树解析控件。`@编号` 须携带同次 `GET /v1/observation` 返回的 `content_signature`，缺少、失效或点击前界面变化均返回 `409 STALE_TARGET`。文本匹配支持精确或折叠等值、剥离状态词缀后等值，以及长度至少为 2 的有界前缀。多种匹配方式合计发现多个可交互控件时，返回 `400 TARGET_AMBIGUOUS` 和候选编号。

- `POST /v1/actions/wait` `{"ms":800}`：`100..15000` 有界自适应等待，页面变化提前结束，急停立即中断。
- `POST /v1/actions/open_url` `{"uri":"obot://..."}`：受作用域围栏打开深链并回读 `foreground_package`。

## 剪贴板、偏好记忆与备份

- `GET/POST /v1/clipboard`：纯文本剪贴板读写；API 33+ 写入附 `ClipDescription.EXTRA_IS_SENSITIVE` 敏感标记，审计只记动作不记正文。
- `GET/PUT/DELETE /v1/memory`：加密键值偏好。键名非空且 ≤64 字符，值 ≤4096 字符，条目 ≤256；`DELETE` 用 `?key=`。
- `POST /v1/backup/export` 与 `POST /v1/backup/import` 以口令加密格式迁移普通配置与偏好，导出口令至少 12 字符。导入保留目标机凭据、任务历史、设备身份、安全和监听设置。手机本机设置页提供完整备份。导入请求上限约 16 MiB，口令错误或载荷无效返回 `400 BACKUP_REJECTED`，原有状态保持完整。
- `DELETE /v1/runtime-logs`：空闲态清空运行日志与截图并归零配额统计；忙碌时返回 `409 BUSY`。

## 可选权限与按需授权

- `GET /v1/permissions`：回全部已注册可选权限的实时授予状态（`id`/`title`/`granted`/`permissions`/`auth_type`/`auth_target`/`hint`/`capability`）。
- 缺权统一回 `403 PERMISSION_REQUIRED`：含 `permission`、`capability`、`granted=false`、`hint`、`auth_type`（`runtime_dialog`/`special_settings`/`app_settings`）与 `auth_target`；不执行原能力，不以空列表或 404 伪装。媒体下载在当前无可见行时，`permission` 为第一项缺失媒体权限（优先级：图片→视频→音频），逐项授权后重查仍无行且各项齐备才回 404。
- `POST /v1/permissions/request` `{"permission":"<id>"}`：调用方须先向用户说明并征得同意；已授权回 `granted=true, launched=false`，未授权拉起系统授权面（运行时弹窗或对应设置页）回 `launched=true`，授予后重调原能力即直接可用，拒绝时礼貌中止；未知标识回 `400 UNKNOWN_PERMISSION`。

## 语音回读

- `POST /v1/voice/listen` `{"timeout_ms":8000}`：触发一轮收音并有界等待识别终态，返回 `transcript` 与 `final`/`timed_out`。
- `GET /v1/voice/transcript`：最近一次转录与 `at_ms`；无记录时 `final=false`。

## 风险拦截

设置同一弹窗内的「风险拦截」默认开启，会拦截密码框、支付/转账/付款/删除、来电界面、`FLAG_SECURE` 与自身界面操作。开启时，收银台、待付款与待最终本人确认提交等常规交接点由模型生成自然中文提示并以「待本人确认」停手；密码框、防截屏、来电、删除等真实风险以「安全风险已停手」展示具体原因。

局域网也可读写该开关（`PATCH /v1/settings {"risk_guard_enabled": false}`），每次变更都写审计日志（来源、旧值→新值）。关闭后软件层不再停手，但两条底线与开关解耦、永不关闭：

- **锁屏禁触控**：设备锁定时原子点击/输入仍被硬拒绝；
- **空快照 fail-closed**：无障碍观察快照不可用时只放行 `Wait`/`Home`/读屏类动作，绝不跳过护栏直发外设。

## 免口令扫码绑板

设置页「免口令绑板」提供两条路径：

1. **扫码绑板**：内置相机扫码解析板面二维码（明文 MAC 或 `obot://pair?mac=...`），直接调用系统 `createBond()` 拉起配对弹窗，配对成功后自动建立控制通道。
2. **按信号选板**：扫码取消或无相机权限时，短扫 `AI Fei-*` 设备并按 RSSI 由强到弱列出尾号供选择。

扫码解码使用 ZXing core 纯本地实现，不依赖 Google Play Services，国产无 GMS 机型可离线使用。

## 客户端挂载

外部 Agent 直接读取仓库根 `.agents/skills/obot-api/SKILL.md`。该文档含全部端点、请求/返回格式、`403/409/413/429` 处理与任务级/原子级选择指南。终端用户零安装分发拷贝 `assets/user_skill/obot/`（与仓内副本除触发开关外正文一致，含 `scripts/find_devices.sh|py|ps1` 双通道发现脚本与 10～20 台并发规范），仅需同局域网 + 手机已开电脑控制 + 系统自带命令行与 `curl` + Agent 看图工具。

最小检查：

```bash
BASE="http://192.168.1.20:8765"
curl -s "$BASE/v1/health"
curl -s "$BASE/v1/observation?include_screenshot=true"
```

任务级异步驱动：

```bash
TASK=$(curl -s -X POST -H "Content-Type: application/json" \
  -d '{"goal":"打开测试 App，在表单输入 Alice 并提交"}' "$BASE/v1/tasks" | jq -r .task_id)
curl -s "$BASE/v1/tasks/$TASK"
```

并发限制：同一时间仅允许 1 个任务或 1 个原子操作，冲突返回 `409`；只读查询与急停不受限。急停（`POST /v1/tasks/stop`、`POST /v1/tasks/{id}/stop`）豁免入站限流，配额耗尽时仍可立即停止。

## 微批、相册媒体、通知与屏幕（t0151）与局域网文件上传（t0156）

- `POST /v1/files`（二进制流，`content-length` 声明 + `x-file-name` 头）：任意类型写入公共 `Download/`，上限 256 MiB、空闲 15 秒/总时限 10 分钟、单槽并发；成功回执 `display_name`（同名实际名）/`mime_type`/`size_bytes`/`content_uri`，失败不留残缺条目。公共目录写入须先授予所有文件访问（未授回 `403 PERMISSION_REQUIRED`，拉起目标为所有文件访问页）；`?root=app` 改写 App 专属下载目录（免系统权限，回执 `path` 为 `app/<文件名>`），同名覆盖。

- `GET /v1/files/list?path=app|public[/子路径]`：列出受控根目录条目（`name`/`path`/`is_dir`/`size_bytes`/`modified_ms`），app 根免权、public 根须所有文件访问；路径须带根前缀且规范化后不出根目录，越界/未知根回 `400 INVALID_PATH`。`GET /v1/files/read?path=`：流式直读文件字节，目录或越界回 400，不存在回 404。

- `GET /v1/contacts?query=&limit=&offset=`：程序化查询通讯录（姓名/号码，支持姓名或号码检索与分页）；`GET /v1/sms?limit=&offset=`：收件箱短信分页查询（发件人/时间/正文）。两者未授权均回 `403 PERMISSION_REQUIRED` 统一缺权结构（`contacts_read`/`sms_read`），不以空列表伪装；审计日志不记录短信正文。

- `POST /v1/actions/batch`：`steps` 为 1..10 步确定性序列（每步 `{"action": "...", ...}`，`action` 支持 launch/open_url/wait/tap/tap_element/double_tap/long_press/swipe/drag/pinch/type/key/back/home），整批共享一次执行槽位；可选 `expect_package` 逐项断言前台包名，`include_observation`（默认 true）、`include_screenshot`（默认 false）。任一步失败/拦截/急停/包名不符即当步短路，响应含 `completed_steps`、每步回执、`stopped_at_index` 与末尾最新 `observation`。

- `POST /v1/media`（二进制流 + `Content-Type`/`X-File-Name` 头，上限 50 MiB）：流式写入系统相册（图片 `Pictures/Obot`、视频 `Movies/Obot`）并确认索引完成，返回 `media_id`/`mime_type`/`size_bytes`/`display_name`/`content_uri`；`GET /v1/media?limit=` 按时间倒序列出图片、视频与音频（`scope` 诚实标明 `all_visible`（图/视/音全授予）/`partial_visible`（部分授予含部分照片）/`app_written_only`（系统拒绝时的写入回退），无任何媒体权限时回统一缺权结构）；`GET /v1/media/{media_id}` 流式回读字节（无权回同一缺权结构，真不存在回 404）；`DELETE /v1/media/{media_id}` 只删本应用写入项。

- `GET /v1/notifications?package=&since_ms=&limit=` / `DELETE /v1/notifications`：未开启通知使用权时回统一缺权结构（`403 PERMISSION_REQUIRED`，`permission=notification_listener`，拉起目标为通知使用权设置页），基础操控主流程不受影响；已授权时读进程内存最近 100 条环形缓存（从不落盘），`DELETE` 清空当前缓存。

- `POST /v1/camera/capture`：程序化静默拍照并落盘到 App 专属下载目录，回 `path`（`app/capture-<时间戳>.jpg`）与字节数，凭路径经文件直读取回；未授相机回缺权结构。

- `GET /v1/location`：单次获取当前位置（纬度/经度/精度米/时间戳）；未授定位回缺权结构，系统定位服务未开或超时无修复回 `503 LOCATION_UNAVAILABLE`。

- `POST /v1/dialer/call` `{"number":"..."}`：直接拨号（须先向用户说明并征得同意）；号码无效回 `400 INVALID_NUMBER`，未授拨号权限回缺权结构且不触发拨号，拒绝时可改走界面拨号盘。

- `GET /v1/screen`、`POST /v1/screen/keep_awake`（`{"enabled": true|false}`，持久化控机常亮）、`POST /v1/screen/wake`（`{"dismiss_swipe": bool}`）：安全锁（密码/图案/指纹）下 wake 回 `409 LOCKED_SECURITY_REQUIRED` 且不下发任何手势；无安全锁且滑动锁下按 `dismiss_swipe` 经外设上滑并回读锁态。唤醒与保活均不绕过系统锁屏凭据。

## 审计与排障

- 审计日志：App 私有目录 `filesDir/api_audit/audit.jsonl`，记录方法、路径、状态、来源、体积与耗时；设置变更额外记录字段与旧值→新值，均不含请求体正文。
- 开启后若无法连接：先确认无障碍服务在运行、手机与客户端同网段、端口未被其他应用占用。
- 返回 `403`：风险拦截或密码框受限，先让持有人确认；`409`：等待当前任务结束或调用 `POST /v1/tasks/stop`；`413`：请求体过大；`429`：降低请求频率（急停除外）。
- 运行日志与步骤截图可通过 `/v1/runtime-logs` 系列接口读取，属于敏感数据；`DELETE /v1/runtime-logs` 可在空闲态清空。
