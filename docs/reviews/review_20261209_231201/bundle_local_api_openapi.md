# bundle_local_api_openapi

## responsibilities

- 极简内置 HTTP/1.1 服务：每连接一请求，Bearer 鉴权、固定窗口限流、请求体/请求行/请求头上限、有界 worker 池、JSONL 审计（open_api_http.kt、api_audit_log.kt）
- 路由与任务账本：ROUTE_SPECS（34 条）为端点存在性/许可方法单一事实来源，ApiExecutionGate 保证同一时刻仅一任务或一原子操作，急停与只读不进闸门（open_api_controller.kt）
- 端侧能力接缝 OpenApiRuntime 与生产适配 StandaloneOpenApiRuntime、服务启停装配 OpenApiServiceHost/OpenApiServerManager（open_api_runtime.kt、standalone_open_api_runtime.kt）
- 推荐端点地址展示：枚举本机非回环 IPv4 并按接口名排除蜂窝/USB/蓝牙后回退回环（open_api_endpoints.kt）
- 服务端测试：鉴权/轮换、限流、互斥 409/急停豁免、原子与管理端派发、过载 503、监听心跳、审计不记 Token/体、Skill 契约 派生（测试三文件）

## interfaces

- HTTP：Authorization: Bearer <token>；全部 /v1 端点见 ROUTE_SPECS（health/tasks/observation/actions/peripheral/wake-words/speech/voice/history/settings/vlm-profiles/runtime-logs）
- OpenApiHttpServer.start(port, bindAddress="0.0.0.0")/stop/isRunning/boundPort；OpenApiServerManager.apply(enabled,port,token,controller,auditRoot) 按 token/port 变化重建
- OpenApiController.handle(ApiHttpRequest): ApiHttpResponse；ApiHttpRequest.bodyJson()；ApiHttpResponse.ok/error/json/jpeg
- OpenApiRuntime：isExecutionBusy/startTask/submitFollowUp/stopAll/observation/execute/peripheral\*/wakeWords\*/speak/triggerListen/history\*/currentConfig/saveConfig/probeVlm/runtimeLogReader
- ApiAuditLog.append(remote,method,path,status,bytes,elapsedMs)；ApiRateLimiter.allow(key)
- OpenApiEndpoints.urls(port)/display(port) 与纯函数 urlsFrom/displayFrom

## dependencies

- org.json（JSONObject/JSONArray/JSONException）、java.net ServerSocket/Socket、java.security.MessageDigest、java.io
- 生产装配依赖 StandaloneAgentHost、LocalAgentStore、AiOuAccessibilityService、RuntimeLogReader/RuntimeLogStore、VlmMultimodalProbe、BundledFirmwareComparator（standalone_open_api_runtime.kt）
- Token 上下文核对（单元外）：ApiTokenGenerator 以 SecureRandom 生成 32 字节并 Base64URL 无填充编码（agent/api_token.kt）；AgentConfig.apiToken 随加密快照经 AndroidKeystore AES-GCM 落盘 noBackupFilesDir（agent/secret_store.kt、local_agent_store.kt）
- 测试依赖 Robolectric + JUnit + HttpURLConnection + 原始 Socket 故障注入 ServerSocket

## flows

- 请求：accept→有界池→读请求行（≤8KiB）/请求头（单行≤8KiB、总≤32KiB）→先限流后 MessageDigest.isEqual 常量时间比对 Bearer→拒绝 Transfer-Encoding、Content-Length>64KiB 回 413→读体→parseQuery→控制器 ROUTE_SPECS 门禁（404/405）→分发→写响应（Cache-Control: no-store、nosniff、Connection: close）→finally 写审计
- 任务：POST /v1/tasks 查 gate+runtime busy（409）→登记账本→gate.tryAcquire(task:<id>)→runtime.startTask 再次抢端侧执行槽→202 running；端侧回调 finishTask 更新账本并按 owner 等值释放 gate；ask_user 释放 gate，POST reply 重新抢槽续跑；stopAll 调 runtime hardStop 后 forceRelease 并标记 stopped（不受闸门阻塞）
- 原子：POST /v1/actions/\* 先构动作→gate.tryAcquire后查 runtime busy→runtime.execute→按 ActionErrorCode 映射 409（BUSY）/403（RISK_BLOCKED/PASSWORD_FIELD_RESTRICTED）/400，finally 释放 gate
- 生命周期：OpenApiServiceHost.sync 要求 apiEnabled、token≥32、无障碍实例非空才 manager.apply；token/port 变化停旧服务以新 token 重建（旧 token 即时失效），停用/服务销毁即停监听；controller/runtime 单例保留跨重启账本

## constraints

- 默认关闭；Token 须≥32 字符（生成值 43 字符），空 Token 时任何请求 401；端口配置 1024..65535 默认 8765（AgentConfig 上下文）
- 请求体默认上限 64KiB，goal/answer/text/speech 上限 4000 字符，坐标 0..1000（optInt 截断浮点），长按与坐标滑动时长 100..5000ms，任务账本上限 100
- 限流默认每来源 IP 每分钟 120 次固定窗口（在鉴权前计数，含失败尝试）；worker 4、队列 8、backlog 16、客户端单次读超时 5s、accept 空闲超时 1s 心跳
- 审计每文件 2MiB 轮转保留 .1 一份，路径截断 512 字符且去 query；审计结构仅 remote/method/path/status/bytes/elapsed_ms
- 远程 PATCH /v1/settings 不得改 apiEnabled/apiPort/apiToken/riskGuardEnabled/hidToken（copy 保留现值），但可改 scope_mode 与执行限额（validated 后持久化）

## decisions

- 决策文档 docs/blueprint/decisions/20261209_open_api_listen_surface.md：保持默认绑 0.0.0.0、不做内置 TLS（靠受控 LAN/VPN/穿透），展示面只给 Wi-Fi 类地址，暴露面靠鉴权+限流+体上限+有界池+审计托底
- ROUTE_SPECS 为端点/方法/参数/成功状态单一事实来源（open_api_controller.kt:676-729），Skill 契约测试与 405 探针均从其派生；已删 runtime-logs 清空端点在路由前显式 404
- 原子错误状态由类型化 ActionErrorCode 决定而非 reason 中文文案（open_api_controller.kt:366-374，防文案改动使 403/409 降级 400），测试以反文案 ExecutionResult 锁定
- gate.release 按 owner 等值释放：任务 owner 为 task:<uuid> 唯一；失败 tryAcquire 绝不替他人释放（测试 failed atomic acquire 锁定），但原子 owner 恒为 "atomic" 存在 forceRelease 后误释窗口（见 f_api_10）
- 密钥不回显：settings 仅回 api_token_configured 布尔，VLM profile 仅回 api_key_configured 布尔（open_api_controller.kt:596-618，测试锁定不回显明文）
- 观测保护字段：allowProtectedFields = !riskGuardEnabled（standalone_open_api_runtime.kt:47），风险拦截开时密码等受保护字段不经 API 明文返回

## evidence

- open_api_http.kt:272-287 先限流、空 token 拒、MessageDigest.isEqual 比对，Bearer 大小写不敏感；283 行在鉴权通过前不读体
- open_api_http.kt:230-252 Content-Length>上限回 413、Transfer-Encoding 回 400、体按上限读入；api_audit_log.kt:17-52 审计签名无头/体参数且 sanitizePath 去 query 截断 512，测试 open_api_server_test.kt:507-521 断言审计不含 token 与体
- agent/api_token.kt:10-13（上下文）SecureRandom 32 字节；agent/secret_store.kt:97-109（上下文）AES-GCM AndroidKeystore 快照存 noBackupFilesDir，agent_backup.kt PBKDF2 600k 加密备份含同一 Token
- open_api_controller.kt:188-227 建任务 409 与 202、229-248 终态回调、250-274 reply 仅 ask_user、296-315 stop 豁免闸门、327-376 原子互斥与类型化状态码，测试覆盖任务全生命周期/并发原子恰一/急停后放行
- open_api_http.kt:98-146 有界池+队列满 503+立刻设读超时，115-146 accept 空闲超时心跳清零失败计数、持续失败停监听并清零 boundPort，测试三件（4.2s 空转/持续失败/心跳重置）锁定
- open_api_controller.kt:96-108 ROUTE_SPECS 门禁与 20261209 决策:88-108 路由清单；open_api_skill_contract_test.kt:24-90 每路由方法/参数/成功码须在 Skill 相邻片段且无真实 Bearer 字面量
- api_audit_log.kt:62-93 固定窗口限流默认 120/60s、bucket 过期替换；open_api_http.kt:344-359 响应头 no-store/nosniff、401 带 WWW-Authenticate

## uncertainties

- 固件对绝对模式 swipe 的 duration_ms 是否钳制不在本仓可见范围（PointerExecutor 仅原样下发字符串），f_api_04 的绝对模式影响需固件证据，相对模式 Thread.sleep 路径已静态确证
- 急停对相对滑动 sleeper 的实际中断链：HardStopController 仅执行已注册取消回调，PeripheralActuator 注册回调是否中断 sleep 未在本单元静态闭合，f_api_04 的滞留时长需设备时序证据
- replyTask 在 submitFollowUp 返回后才回写 running（open_api_controller.kt:260-272）：下游 scope.launch 异步与 VLM 延迟使并发回调竞态窗口极小，现有测试为手动回调，静态无法证明可达频率
- firmware-upgrade 不持 gate（open_api_controller.kt:557-571）：下游 tryReserveOtaUpgrade 同步预留已挡实际并发，busy 检查后竞态回 400 而非 409 的可观察性取决于调度，未计入 finding
- runtime-logs ".." 的实际可读面取决于设备 filesDir 下同名 task.json/steps.jsonl 是否存在及 reader 其他调用方，静态仅确证一级逃逸与固定文件名（f_api_07）
- OpenApiEndpoints 接口名假设（wlan/ap/eth/tun 命名随设备/系统版本变化、IPv6-only Wi-Fi 回退回环而实际监听 IPv4），真机接口枚举证据不在静态范围；该问题仅影响展示面（f_api_02 证据已注明）
- VLM base_url 指向私网/保留地址时经 probe/任务发往该地址是否应拦截属产品决策（自定义端点为既定功能，Skill 未声明私网禁令），且调用方须已持 Token，未以 SSRF 计入 finding
- 鉴权失败/413 时未读请求体即关连接在不同客户端下响应丢失概率（未读数据触发 RST 与已发响应竞争）静态不可证；现有 HttpURLConnection 小体测试不能外推大体/慢客户端

## Findings

- [High][90] src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:438 — 远程设置可把 DEV_TEST 切成 DAILY，被围栏的调用方能自行解除围栏

    - ID: f_api_01; verification: static
    - Evidence: open_api_controller.kt:434-457 PATCH/POST /v1/settings 接受 scope_mode 并 saveConfig 持久化，无本机确认、无 gate/busy 检查，任务运行中同样可达; open_api_controller.kt:437-454 copy 保留 riskGuardEnabled（该安全开关仅本机），scope_mode 却在远程可改字段内; docs/guides/open_api.md:19 声明开发测试模式仍只允许测试靶场与系统界面；SKILL.md:196 将 scope_mode 列为远程可改、风险开关列为仅本机，两处安全边界不一致; standalone_agent_host.kt:561-569（单元外上下文）executeAtomicAction 每次从持久化配置读 scopeMode 作 packageAllowed，切换对后续原子与任务即刻生效
    - Impact: DEV_TEST 部署下，持 Token 的测试/自动化调用方无需手机持有人到场即可切 DAILY，操作任意第三方应用与账号，围栏目的被远程自解除；运行中改设置还可在任务途中放开后续步骤。
    - Fix: 将 scope_mode 移出远程可改字段，与 risk_guard_enabled 同级仅本机 UI 修改（GET 仍可报告当前值）；如确需远程切换，须本机二次确认且 busy 时拒绝 409 并写审计。

- [Medium][95] src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:54 — 明文 HTTP 默认绑 0.0.0.0，局域网窃听可获取 Bearer Token（决策已记录残余风险）

    - ID: f_api_02; verification: static
    - Evidence: open_api_http.kt:54 start(port, bindAddress="0.0.0.0") 为默认绑定；open_api_http.kt:416 manager 以 start(port) 创建服务，未传收窄绑定; open_api_endpoints.kt:20-27 仅过滤展示 URL 的接口名，监听面不变，蜂窝/热点/VPN 接口同样可达; docs/blueprint/decisions/20261209_open_api_listen_surface.md:5,15 明示明文 HTTP + 单 Token、主要残余风险为局域网旁路窃听 Token，不做 TLS 靠受控网络假设
    - Impact: 同网/VPN/热点/蜂窝可达对端被动嗅探明文 Authorization 后可完全驱动手机（风险拦截关闭时含密码输入）；展示过滤给人收窄错觉。
    - Fix: 默认绑选出的 LAN 地址或回环、0.0.0.0 作显式 opt-in 并在开启页显著提示监听面；或内置 TLS/强制可信隧道。若维持决策，须在开启确认中明示残余风险而非仅展示地址。

- [Medium][85] src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:318 — 无总时限的慢速滴灌可长期占满有界 worker 并饿死急停

    - ID: f_api_03; verification: static
    - Evidence: open_api_http.kt:134,211 仅设 soTimeout=clientTimeoutMs（默认 5000ms）作单次读超时，318-331 readLine 逐字节循环与 306-316 readBody 循环均无绝对 deadline 检查; open_api_http.kt:362-365 worker=4/队列=8，225 先读头、272 读完整头后才进 rateLimiter.allow，未认证慢速连接在限流前已占 worker 与排队槽; open_api_http.kt:136-139 仅队列满回 503，慢速连接不增加该计数
    - Impact: 未认证 LAN 对端以小于 5s 间隔滴灌请求行/请求头即可长期占满 4 worker + 8 队列，health/stop/任务请求被饿死或 503，急停可用性被未认证者破坏（与决策“无 Token 只能得 401”假设不符）。
    - Fix: serve 设绝对 deadline（accept 后限定读完请求头总时长、读完体总时长），readLine/readBody 循环内查 clockMs 超时即断开；计数未认证连接占用时长。

- [Medium][88] src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:401 — 语义滑动分支未校验 duration_ms，可传负数或超大时长

    - ID: f_api_04; verification: static
    - Evidence: open_api_controller.kt:396-402 语义分支 body.optInt("duration_ms",350) 未做范围检查直接构造 Swipe；同文件 381-382 坐标分支与 124 长按均校验 100..5000; pointer_executor.kt:81（单元外上下文）相对模式 sleeper(durationMs.toLong()) 即 Thread.sleep，68-73 绝对模式把 durationMs 原样拼入固件命令; open_api_controller.kt:444 测试语义滑动（open_api_server_test.kt）仅用合法 direction/magnitude，未测越界 duration
    - Impact: 相对模式下超大值（如 Int.MAX 约 24 天）可长期保持按下并占住 worker/gate（急停对 sleeper 的中断链静态未闭合）；负数在 press 后抛错，靠 safeRelease 兜底。
    - Fix: 两分支共用 duration 解析并校验 100..5000，越界回 400；下游 sleeper 前再 coerceIn 作防御。

- [Medium][90] src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:273 — 急停仍受固定窗口限流，窗口耗尽时回 429 而非执行停机

    - ID: f_api_05; verification: static
    - Evidence: open_api_http.kt:272-286 authenticateHeaders 先 rateLimiter.allow(remote) 于 Token 校验之前，所有路由共用同一桶（含 stop）; open_api_controller.kt:296-309 stopAll 本身豁免 gate 直接 hardStop，但到不了控制器时不执行; SKILL.md:33,93 声明急停不受互斥阻塞、永远可用，限流豁免未在契约中出现
    - Impact: 正常任务轮询或共享 NAT 来源 IP 耗尽 120 次/分钟后，急停在窗口剩余时间（≤60s）内被限流拒绝，紧急停止延迟。
    - Fix: Token 校验通过后对 stop 路径豁免限流或用独立桶（未认证尝试仍须计数以防猜 Token），并在 Skill 注明豁免边界。

- [Low][75] src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:551 — 管理类写接口未入执行闸门，运行中可断外设/改配置/清历史

    - ID: f_api_06; verification: static
    - Evidence: open_api_controller.kt:551-555 writeAction 仅查方法；142-162 外设 connect/disconnect/unpair、唤醒词选择、speech、voice listen 均经此且无 busy 检查; open_api_controller.kt:422-426 history DELETE、429-461 settings、463-514 vlm CRUD/probe 均无 gate.isBusy 检查，仅任务（188-194）、原子（327-347）、固件升级（559-561）有 busy 检查; SKILL.md:31-33 同一时刻仅一任务/原子，豁免仅只读查询与急停
    - Impact: 任务/原子运行中远程断开或解绑外设（下游 closeSessionLocked）、切换模型与设置、清空历史、发语音可干扰在途任务，互斥契约在管理面不完整。
    - Fix: 上述写端在 busy 时回 409（stop 与只读不变），或逐端点在 ROUTE_SPECS/Skill 明确豁免并补运行中调用测试。

- [Low][85] src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:532 — runtime-logs 的 task_id 未校验 "."/".." 即传入文件读取层

    - ID: f_api_07; verification: static
    - Evidence: open_api_controller.kt:516-545 rest[0] 原样传 readTaskMeta/readScreenshot，93 按 '/' 切分后单段仍可为 ".." 或 "."; runtime_log_store.kt:505（单元外上下文）taskDir=File(root,taskId) 无 canonical 前缀校验，397-415 以固定 task.json/steps.jsonl/step\_\*.jpg 读文件; 路径 %2f 不解码且按 '/' 切分使多级 ../ 落 404，当前可达面限一级父目录/root 的固定文件名
    - Impact: 已认证调用方以 task_id=".." 可探测父目录 filesDir 下同名文件（通常不存在）及 root 自身合成 meta；属纵深防御缺口，reader 一旦泛化即成路径遍历。
    - Fix: task_id 按预期 ID 格式白名单校验（拒绝 .、.. 与路径分隔符），或在 reader 以 canonicalPath 校验仍位于 root 下。

- [Low][90] src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:89 — 500 错误回显底层异常 message，泄漏内部细节

    - ID: f_api_08; verification: static
    - Evidence: open_api_controller.kt:88-90 handle 兜底回 500「开放 API 内部错误：${error.message}」; open_api_controller.kt:342-343 原子执行异常同样回显 error.message
    - Impact: 已认证调用方从异常文本获知下游执行器/存储/提供方内部状态、路径或设备细节，扩大探测面（不直接越权读数据）。
    - Fix: 对外统一通用 500 文案与错误码，detail 仅记本机日志/审计（不含 Token 与请求体）并附关联 ID。

- [Low][90] src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:257 — serve 异常后未写响应即关连接，客户端收空回复而审计记 400

    - ID: f_api_09; verification: static
    - Evidence: open_api_http.kt:244 parseQuery 在 try 内构造请求，339 URLDecoder.decode 对 %ZZ 等畸形转义抛 IllegalArgumentException; open_api_http.kt:256 writeResponse 仅在 try 末尾，257-258 catch 仅改 response 变量为 400，259-268 finally 关 socket 并按该变量审计，未补写响应
    - Impact: 带畸形查询的已认证请求收到无 HTTP 响应的连接关闭（客户端表现为 reset/empty），审计却记 status=400，排障与客户端重试语义不一致。
    - Fix: catch 中 best-effort 补写 writeResponse（输出已失败时除外），或 parseQuery 对畸形转义容错并返回正常 400 响应路径。

- [Low][85] src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:330 — 原子操作共用常量 gate owner "atomic"，急停释放后旧原子可误释新原子占有

    - ID: f_api_10; verification: static
    - Evidence: open_api_controller.kt:330-346 每原子 owner="atomic" 且 finally release(owner)；27-29 gate.release 仅 owner 相等时清除; open_api_controller.kt:296-298 stopAll forceRelease 清空在途 owner，时序 A 原子持有→forceRelease→B 原子同名再持有→A finally release("atomic") 清掉 B 的持有; 任务 owner 为 task:<uuid> 唯一（206,247），无此问题，证明该根因在常量 owner
    - Impact: 控制器层互斥不变量被破坏，health busy 与新建任务的 gate 判断在窗口内失真；实际并发仍由下游 atomicRunning 与 isExecutionBusy 二次阻挡，属纵深缺口。
    - Fix: 每原子调用生成唯一 owner（如 atomic:<uuid> 或 AtomicLong 序号），与 task owner 对称。

- [Low][95] src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:110 — 任意方法请求 /v1 空路径绕过 ROUTE_SPECS 方法门禁回 health 200

    - ID: f_api_11; verification: static
    - Evidence: open_api_controller.kt:96-108 仅 v1 非空时查 spec 方法，110 emptyList 与 health 同分支且不查 method; open_api_controller.kt:682 ROUTE_SPECS 仅登记 GET /v1/health，无 /v1 条目；POST /v1/health 回 405 而 POST /v1 回 200
    - Impact: 契约不一致（仅状态探针误判）：health 仍须 Token 且只读 busy，无数据面越权。
    - Fix: 增加 /v1 的 GET spec 或在 empty 分支显式仅 GET 走 health、其余回 405/404。

- [Low][80] src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:620 — VLM 档案数量与字段长度无上限，可膨胀加密配置快照

    - ID: f_api_12; verification: static
    - Evidence: open_api_controller.kt:620-632 profileFromJson 未限 id/display_name/base_url/api_key/model 长度，471-476 POST 直接 upsert 并 saveConfig; agent_config.kt:48-58（单元外上下文）upsert 无数量上限，vlm_profile.kt:25-33 validationError 仅非空/格式校验; 体上限 64KiB 与限流 120/min 仍允许每分钟新增 120 个档案（id 可省略自动生成 UUID）
    - Impact: 已认证调用方持续新增档案使加密状态膨胀，每次 loadConfig 全量解密解析变慢、每次保存重写变大，形成自助可用性退化。
    - Fix: 档案数量上限（如 ≤20）与各字段长度上限在 profileFromJson/validationError 校验，超限回 400。

- [Low][90] src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:331 — 边界路径缺回归测试：空路径方法、语义滑动时长、畸形查询、.. task_id、stop 限流

    - ID: f_api_13; verification: static
    - Evidence: open_api_server_test.kt:331-339 方法探针仅遍历 ROUTE_SPECS 模板，覆盖不到 /v1 空路径; open_api_server_test.kt:444 语义滑动仅测合法 direction/magnitude，无 duration 越界用例；api 测试目录静态检索 %ZZ、runtime-logs/.. 、stop+429 无命中; open_api_server_test.kt:483 settings 仅测切 DEV_TEST，未测远程切 DAILY 与任务中改设置语义
    - Impact: 上述围栏、时长、限流、遍历与畸形查询边界回归无法被现有套件发现；Skill 契约测试只能证明文档与路由表自洽。
    - Fix: 补对应 HttpURLConnection/原始 Socket 用例，断言状态码与无执行副作用（FakeRuntime 调用计数不变）。

## views

```json
{
  "security": {
    "status": "completed",
    "reviewer": "subagent_local_api_openapi"
  },
  "correctness": {
    "status": "completed",
    "reviewer": "subagent_local_api_openapi"
  },
  "contracts": {
    "status": "completed",
    "reviewer": "subagent_local_api_openapi"
  },
  "performance": {
    "status": "completed",
    "reviewer": "subagent_local_api_openapi"
  },
  "design": {
    "status": "completed",
    "reviewer": "subagent_local_api_openapi"
  },
  "robustness": {
    "status": "completed",
    "reviewer": "subagent_local_api_openapi"
  },
  "tests": {
    "status": "completed",
    "reviewer": "subagent_local_api_openapi"
  },
  "documentation": {
    "status": "completed",
    "reviewer": "subagent_local_api_openapi"
  }
}
```

## files_reviewed

```json
[
  "src/app/src/main/java/com/aiou/agent/api/api_audit_log.kt",
  "src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt",
  "src/app/src/main/java/com/aiou/agent/api/open_api_endpoints.kt",
  "src/app/src/main/java/com/aiou/agent/api/open_api_http.kt",
  "src/app/src/main/java/com/aiou/agent/api/open_api_models.kt",
  "src/app/src/main/java/com/aiou/agent/api/open_api_runtime.kt",
  "src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt",
  "src/app/src/test/java/com/aiou/agent/api/open_api_endpoints_test.kt",
  "src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt",
  "src/app/src/test/java/com/aiou/agent/api/open_api_skill_contract_test.kt"
]
```
