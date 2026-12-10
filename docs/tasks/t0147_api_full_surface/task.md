# Task spec

## 背景

在局域网零鉴权电脑控制（`t0145`）与 `bridge` / `standalone` 双变体（`t0150`）就绪后，现行开放 API 相比 App 内部已有能力仍缺少多处关键投影：外部电脑 Agent 在无 Python / 无 `jq` 的原生系统环境下缺少直接落盘 `image/jpeg` 的实时二进制截图接口，同时缺少已安装应用枚举、就绪诊断查询、完整设备与电量状态、按 `@编号`/文本语义点击、自适应等待、深链直达、剪贴板读写、偏好记忆、全量设置字段、审计日志查询、口令加密备份导入/导出及空闲态运行日志清理接口。本 task 复用既有内部组件一次性补齐上述基础开放 API 能力面。

## 契约区

### 范围

- 实时二进制直出截图 `GET /v1/screenshot`：支持可选查询参数 `max_short_side`（`480..1080`，默认沿用当前配置）与 `quality`（`40..95`，默认 `78`），按需截帧并直接以 `Content-Type: image/jpeg` 输出二进制字节（不包 Base64 JSON），供外部客户端用单条 `curl -o` 直接保存图像；遇锁屏、`FLAG_SECURE`（风险拦截开启时）或截图失败返回明确 HTTP 错误码（`403`/`503`）与类型化 JSON 错误。
- 查询类新增：
    - `GET /v1/apps?query=`：复用 `InstalledAppResolver` 返回可启动应用名称与包名列表并支持子串过滤（`DEV_TEST` 模式下严格遵守既有测试靶场与许可系统包围栏）；
    - `GET /v1/readiness`：返回与端侧诊断同源的无障碍、后台通知/保活、外设连接与 HID 就绪状态（`standalone` 含 VLM 状态，`bridge` 标记 VLM 不适用）；
    - `GET /v1/device`：在 `t0145` 的 `device_id`/`device_name`/`device_group`/`edition` 基础上补齐机型、Android 版本、屏幕分辨率、电量百分比与充电状态（不可得字段显式 `null`）；
    - `GET /v1/audit?limit=`：读取既有 `audit.jsonl` 最近条目（方法/路径/状态/来源/体积/耗时，不含敏感正文）。
- 基础动作类新增：
    - `POST /v1/actions/tap_element {"target": "@2" | "搜索"}`：按当屏最新结构树解析目标中心点并核验窗口内容签名（防同包页面跳变误点旧缓存节点，`review_20261209_231201` A20），在既有精确/折叠等值匹配后新增「剥离标准无障碍状态词缀（如 `，未选中`/`，已选中`/`，已勾选`/`，按钮` 等）等值匹配」与「长度 ≥2 且排除否定反义前缀（如 `未`/`不`）的唯一前缀匹配」（吸收 `t0143` 主根因三），多于 1 个可交互候选一律返回 `TARGET_AMBIGUOUS` 与候选 `@编号`，绝不静默点击首项；经外设执行点击并过风险门禁；
    - `POST /v1/actions/wait {"ms": n}`：在有界上限（如 `100..15000 ms`）内复用自适应等待并受急停即时中断；
    - `POST /v1/actions/open_url {"uri": "..."}`：打开深链 URI 并回读最新前台包名（受 `DEV_TEST` 围栏约束）。
- 数据、设置与维护面：
    - `GET/POST /v1/clipboard`：读写系统纯文本剪贴板；写入在 API 33+ 附加 `ClipDescription.EXTRA_IS_SENSITIVE` 敏感标记，审计日志仅记动作不记文本内容；
    - `GET/PUT/DELETE /v1/memory`：读写加密键值偏好存储（执行键名非空及条数/长度上界校验，`review_20261209_231201` A13）；
    - `GET/PATCH /v1/settings`：补齐 `pointer_policy`、`theme_mode`、`api_port`（修改后热重启监听至新端口）、`api_enabled`（置 `false` 时先写成功响应与审计再停监听）；`standalone` 变体同步支持 `voice_source_mode`；`scope_mode` 与 `risk_guard_enabled` 保持协同有效；
    - `POST /v1/backup/export` 与 `POST /v1/backup/import`：复用既有口令加密备份格式与完整性校验（导入采用独立请求体上限，全量校验通过后原子替换快照并保留当前监听可达性或按备份配置切换，口令错误原样保留现状）；
    - `DELETE /v1/runtime-logs`（或 `POST /v1/runtime-logs/clear`）：无在途任务/动作时清空运行日志与截图并重置配额统计，忙碌时返回 `409 BUSY`；
    - 语音转录回读（仅 `standalone` 变体生效，`bridge` 维持 `501 UNSUPPORTED_IN_BRIDGE`）：`POST /v1/voice/listen` 有界等待识别完成返回 `transcript` 与 `final`/`timed_out` 标记，`GET /v1/voice/transcript` 返回最近一次转录与时间戳。

### 非范围

- 双指捏合、双击、慢速拖拽与系统新功能键（归 `t0148`）。
- 微批动作序列 `batch`、相册媒体推拉、通知栏监听与屏幕常亮唤醒（归 `t0151`）。
- 真机外设物理点击、独立版真人语音、现场停服恢复及受保护画面补验（归 `t0157`）。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [x] AC-0001：`GET /v1/screenshot` 返回合法 `image/jpeg` 字节且图像短边符合 `max_short_side` 约束；`quality` 越界返回 `400`；风险拦截开启且命中受保护/密码画面或锁屏时返回 `403` 类型化错误且不泄漏图像字节。
- [x] AC-0002：`GET /v1/apps?query=` 支持子串过滤并在 `DEV_TEST` 下严格只返回许可包；`GET /v1/readiness`、`GET /v1/device`（含机型/系统版本/电量/充电态/名称分组）、`GET /v1/audit?limit=` 返回真实结构且审计不含敏感正文。
- [x] AC-0003：`POST /v1/actions/tap_element` 支持 `@编号`、等值文本及状态词缀剥离/有界唯一前缀匹配（如 `"价格最低"` 唯一命中 `"价格最低，未选中"`、`"消息"` 唯一命中 `"消息(3)"`，且查询 `"选中"` 不误命中 `"未选中"`）；同名或多词缀/前缀候选 ≥2 项返回 `TARGET_AMBIGUOUS`；页面内容签名变化后旧 `@编号` 不误点新控件；`wait` 受急停立即中断；`open_url` 遵守作用域围栏并回读前台包名。
- [x] AC-0004：剪贴板读写往返一致且审计不记剪贴板正文；偏好记忆 `PUT/GET/DELETE` 加密往返一致且拒绝空键与超限键值。
- [x] AC-0005：`PATCH /v1/settings` 新增字段逐项校验并可回读：`pointer_policy`、`theme_mode`、`api_port`（改端口后新端口可访问）、`api_enabled=false`（返回 `200` 后停止监听）；非法枚举值返回 `400` 且原配置不变。
- [x] AC-0006：LAN 口令备份往返恢复普通配置与偏好，保留目标设备凭据、任务历史、身份、安全和监听设置。错误口令或无效载荷返回 `400` 且现状零损坏。运行日志清理在空闲态成功清空并归零统计，忙碌态返回 `409 BUSY`。
- [x] AC-0007：`standalone` 变体下 `POST /v1/voice/listen` 与 `GET /v1/voice/transcript` 正确返回转录终态或 `timed_out=true`；`bridge` 变体下两路由返回 `501 UNSUPPORTED_IN_BRIDGE`。
- [x] [deploy] AC-0008：真机联调时，`curl -o` 直拉 `/v1/screenshot` 产出可正常解码的手机实屏 JPEG，`/v1/apps` 返回匹配应用，`/v1/device` 返回电量和机型，加密备份可导出并导入，旧观察签名下 `tap_element` 返回 `409 STALE_TARGET`。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- AC-0008：依赖真机 `PackageManager`、`BatteryManager`、真实屏幕捕获与局域网 HTTP 传输，以真机命令回执、解码校验及日志留证替代，登记于 `progress.md`。其余 AC 均通过 JVM 单测与 `ROUTE_SPECS` 契约测试自动验证。

## 上下文区

- 关联 spec：docs/specs/lan_bridge_fleet_control.md
- 来源：t0143（吸收共享底层 `resolveTarget` 无障碍状态词缀与唯一前缀匹配根因）、review_20261209_231201（吸收 A7 剪贴板敏感标记、A13 记忆上界校验、A20 `@编号` 内容签名校验）

### 有意不测

- 超大备份文件分片上传：备份文件不含运行日志截图（`t0122` 既有设计），单请求端点级放宽上限（如 `4 MiB`）即可完整覆盖。

### 测试策略

- JVM 单测：逐路由参数校验、方法门禁（`405`）、互斥门禁（`409`）、`DEV_TEST` 围栏、`bridge`/`standalone` 变体分流及内存/临时文件往返单测。
- 真机抽验：魅族 20 执行 AC-0008 端到端核验。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

无

### 风险与回退

- 风险：远程将 `api_enabled` 置 `false` 会使手机停止 HTTP 监听（之后只能在手机屏幕重开）；须确保响应字节先 flush 再异步停服，并在文档与 `t0146` Skill 中明确标注自锁语义。
- 回退：revert 本提交恢复既有路由集合。

### 依赖与约束

- depends_on：t0150（建立在 `t0145` 零鉴权底座与 `t0150` 双变体架构之上）。
- 约束：全部新增路由必须登记入单一权威 `ROUTE_SPECS` 表。

### Finalization 时更新的 blueprint

- `docs/blueprint/architecture.md`：更新开放 API 路由全表与 `/v1/screenshot` 二进制直出契约。
- `docs/guides/open_api.md`：补充新增查询、动作、剪贴板、备份与设置热更接口说明。
