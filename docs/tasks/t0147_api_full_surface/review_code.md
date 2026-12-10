# Task review t0147（reviewer_focus: 代码）

- task：`t0147_api_full_surface`
- spec：`docs/tasks/t0147_api_full_surface/task.md`
- diff_anchor：`95f50b56dc3386e92919892787290da21c88281b`
- target：`git diff 95f50b56dc3386e92919892787290da21c88281b`
- round：1
- reviewed_at：2026-12-10T16:57:00+08:00

reviewed_scope: fa85d6b12402c1ce

## Findings

### t0147_code_f0001 - 密码画面可返回 JPEG

- 严重度：critical
- 锚点：AC-0001
- 位置：`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:250`、`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:763`
- 问题：无系统 `FLAG_SECURE` 的普通密码输入画面仍可能由无障碍服务成功截图。运行时只在捕获前检查锁屏，并把每个成功捕获直接作为 JPEG 返回。已存在的 `AccessibilityUiObserver` 密码画面信号完全没有进入此路径。风险拦截打开时应返回 403。
- 建议：在生产捕获链路复用现有密码画面与锁屏判定，验证帧与当前受保护状态后再释放图像响应。覆盖可成功捕获的密码页。

### t0147_code_f0002 - 共享观测签名可把旧编号解释成新控件

- 严重度：critical
- 锚点：AC-0003
- 位置：`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:83`、`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:317`、`src/app/src/main/java/com/aiou/agent/agent/observation_models.kt:114`
- 问题：省略签名时按进程最后一次观测判断。客户 A 观察后换页，客户 B 观察新页并更新共享签名，A 的旧编号随后按新页匹配。显式签名也只覆盖前 48 项与截断展示文本，更靠后或同展示前缀的目标变化可能无法识别。解析与主机效应操作前置校验分别取树，后者没有复核原目标绑定。
- 建议：编号请求绑定调用方提供的观测证明，用稳定的完整编号映射摘要验证，并在效应操作前核验目标仍与本次解析一致；同步更新调用文档。

### t0147_code_f0003 - 同一查询内多个可交互匹配仍可能点中首项

- 严重度：important
- 锚点：AC-0003
- 位置：`src/app/src/main/java/com/aiou/agent/agent/observation_models.kt:225`、`src/app/src/main/java/com/aiou/agent/agent/observation_models.kt:249`、`src/app/src/main/java/com/aiou/agent/agent/observation_models.kt:261`
- 问题：歧义只在各匹配阶段独立计数，且一有匹配就返回。并列两个可交互控件，如「价格最低」与「价格最低，未选中」，精确命中前者后跳过词缀匹配，两个均可匹配的目标无法得到契约要求的歧义回执。重复 view ID 的可交互候选也经 `firstOrNull` 静默选首项。
- 建议：对该端点汇总达到准入语义的可交互候选并按控件身份去重，统一判定歧义，同时覆盖跨匹配阶段与重复 view ID。

### t0147_code_f0004 - 深链未核验最终接收方，前台回执可直接返回旧界面

- 严重度：important
- 锚点：AC-0003
- 位置：`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:343`、`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:355`、`src/app/src/main/java/com/aiou/agent/agent/peripheral_actuator.kt:215`
- 问题：`open_url` 对深链只验证 scheme，随后启动未限定包名的 Intent，测试模式下没有验证实际接收应用是否在围栏。新活动异步展示前，读取到原应用的非空包名就立即宣称打开成功。此路由也直接调用 launcher，未走主机统一的缺快照效应动作底线。
- 建议：解析并限定允许的接收方，复用主机效应动作门禁，返回动作后的前台确认结果。等待超时或无法确认时应明确反馈。

### t0147_code_f0005 - 记忆条目配额在存储锁之外检查

- 严重度：important
- 锚点：AC-0004
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:916`、`src/app/src/main/java/com/aiou/agent/agent/local_agent_store.kt:65`
- 问题：已有 255 项时，两次并发新键写入可分别读取同一键集合并各自通过配额检查。存储随后串行写入两项，均返回成功，结果突破 256 项上界。
- 建议：在同一存储事务中校验最新版键集合并完成写入，区分配额拒绝和存储故障。

### t0147_code_f0006 - 新设备设置写入被无关模型配置拦截

- 严重度：important
- 锚点：AC-0005
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:605`、`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:610`、`src/app/src/main/java/com/aiou/agent/agent/agent_config.kt:77`
- 问题：全新 bridge 没有任何模型配置，提交有效 `api_port`、`api_enabled=false` 或界面偏好时仍调用以 VLM 为首项的全配置校验，直接返回 400。已有模型时，`api_port` 非数值又被 `optInt` 静默替换为原值并返回 200。
- 建议：把普通设置校验与模型就绪判断分开，对提交的端口严格校验 JSON 整数和范围。

### t0147_code_f0007 - 停服回调可由其他请求提前执行

- 严重度：important
- 锚点：AC-0005
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:85`、`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:646`、`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:259`
- 问题：给所有 worker 共享同一个延迟动作槽。关闭请求更新开关但还未发送响应时，同期读请求可取走并先执行关停动作。若发出更新的连接抛出写失败且无后续请求，配置已变更，监听同步却没有发生。设置审计的旧值也在存储事务之前读取，并发写入时可漏记或错记状态变化。
- 建议：把监听动作归属到发起更新的单个响应，响应结束时收尾，并使用存储锁内的真实旧值计算变更和审计。为并发响应、客户端断开及写失败加验证。

### t0147_code_f0008 - 切换至占用端口后回报成功并丢失原监听

- 严重度：important
- 锚点：AC-0005
- 位置：`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:451`、`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:408`
- 问题：端口合法但已被占用时，旧监听先被关闭，新监听绑定失败。设置请求已经回报 200，配置端口也已落盘，调用方无法从新旧任一端口恢复。
- 建议：保留旧监听直至新监听完成绑定，在失败时保持原配置和可达地址，返回可诊断的冲突或失败状态。

### t0147_code_f0009 - 远程导出会交付当前模型秘钥和外设口令

- 严重度：critical
- 锚点：行为缺陷：开启电脑控制时，无凭证的 LAN 调用方可导出现有云 API 密钥及外设口令。
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:931`、`src/app/src/main/java/com/aiou/agent/agent/local_agent_store.kt:76`、`src/app/src/main/java/com/aiou/agent/agent/agent_state.kt:21`
- 问题：备份使用请求提供的口令加密完整设备快照。该口令保护了备份文件传递后的机密性，但无法授权当前调用方读取已存在的凭据。端点把模型密钥和 HID 口令所在的完整快照交付给能访问 LAN 零鉴权入口的客户端。
- 建议：明确区分 LAN 可移植设置备份与本机完整敏感备份。LAN 端保留当前设备凭据、不导出设备密钥，或由用户明确确认完整口令备份的本机授权边界。

### t0147_code_f0010 - 导入覆盖监听设置却没有同步，也没有保留原配置

- 严重度：important
- 锚点：AC-0006 与契约区口令备份的监听可达性
- 位置：`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:402`、`src/app/src/main/java/com/aiou/agent/agent/local_agent_store.kt:85`、`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:509`
- 问题：导入包含旧端口或关闭监听的备份时，直接持久化替代快照却未改监听，立即查询与当前监听地址不一致。下次重启或服务同步才按已导入的设置切换，原接口可能突然不可达。实施笔记称保留当前监听，并无对应存储逻辑。
- 建议：在导入事务中保留当前监听字段，或使用具备成功确认与失败恢复的监听切换流程同步生效；从旧端口和已关闭状态的备份验证实际行为。

### t0147_code_f0011 - 清日志未领取互斥槽且删除失败可回报成功

- 严重度：important
- 锚点：AC-0006
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:969`、`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:409`、`src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:338`
- 问题：空闲检查与清理之间未占用控制器或主机执行槽，任务能在检查后、删除前取得执行权。实际删除和建目录结果、清理等待超时均未传回调用方，删除失败时仍可收到 200 且统计直接被清零。
- 建议：清理与任务、动作共用主机执行槽，等待存储层确认删除完成，失败时返回失败并保留真实统计。

### t0147_code_f0012 - 语音监听请求与实时转录未绑定同一轮

- 严重度：important
- 锚点：AC-0007
- 位置：`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:419`、`src/app/src/main/java/com/aiou/agent/agent/voice_transcript_tracker.kt:31`、`src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:496`
- 问题：先触发收音再建立等待基线，较早发布的有效终态会被当作基线而超时。异步识别记录只有文本和时间戳，没有捕获轮次。多个请求或其他来源的录音可覆盖共享等待者，唤醒后读全局最新值也可能读到另一轮。
- 建议：触发前注册可取消的轮次，并通过已有捕获 token 传回该轮终态。等待资源应在成功、超时或中断后都释放。

### t0147_code_f0013 - 审计读取没有使用轮转锁并解析全部历史

- 严重度：minor
- 锚点：行为缺陷：同一批读取过程中轮转，可遗漏轮转前历史。
- 位置：`src/app/src/main/java/com/aiou/agent/api/api_audit_log.kt:77`
- 问题：读两个文件时没有使用写侧共享锁，两次读取之间轮转就可能跨不同代际取样。即使只请求一条，仍一次性把两个文件的全部行和 JSON 对象保留到完成。
- 建议：在文件锁内取得一致快照，按请求上限挑选尾部记录，避免构造所有记录对象。

## 结论

- 本轮新发现：13 条
- 未进表的提示：新增内容继续扩大 `open_api_controller.kt`（1210 行）、`standalone_agent_host.kt`（2548 行）、`standalone_open_api_runtime.kt`（624 行）、`peripheral_actuator.kt`（537 行）、`AiOuAccessibilityService.kt`（404 行）与 `voice_dialog_coordinator.kt`（639 行）。`api_full_surface_test.kt` 为 793 行。规模提示不作为阻断理由。设置更新的控制流复杂度超过 15，应与监听、校验缺陷一起收敛。
- 总体判断：FAIL。当前实现存在截图隐私、控件目标绑定、监听迁移和加密凭据边界问题。范围核对采用用户批准的真机与人工补验拆项，已检查契约、安全、正确性、资源、维护性、故障处理与文档。
- 系统性 follow-up：`t0157` 已登记真机外设和人工补验。以上阻断项属于当前交付。

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。生产成功截图分支没有检查密码画面，见 f0001。
- AC-0002：TICK-VALID，re_verified。应用列表按作用域过滤，设备使用系统电量来源，就绪复用体检，审计追加元数据并剥除查询参数。
- AC-0003：TICK-VOID，re_verified。共享签名、候选提前返回、未验证深链目标与前台迁移违反契约，见 f0002 至 f0004。
- AC-0004：TICK-VOID，re_verified。加密记忆更新时没有在存储锁内验证条数，见 f0005。
- AC-0005：TICK-VOID，re_verified。新 bridge 的设置更新无法通过模型校验，且监听迁移存在并发及绑定失败问题，见 f0006 至 f0008。
- AC-0006：TICK-VOID，re_verified。配置导入与监听状态脱节，空闲清理未占用执行槽且吞掉失败，见 f0010、f0011。
- AC-0007：TICK-VOID，re_verified。收音与终态等待没有共享轮次标识，见 f0012。
- AC-0008：TICK-VALID，trust_prior。沿用真机证据，独立解码了 720 × 1600 JPEG 并核对应用、电量、备份和陈旧签名回执。本轮未修改真机状态。

coverage = 7 / 8

verdict: FAIL

## Round 2 (2026-12-10T17:38:14+08:00)

reviewed_scope: 7bf4c97eb17eb05c

### Findings

### t0147_code_f0014 - pointer/theme 审计旧值仍在事务外读取

- 严重度：minor
- 锚点：行为缺陷：并发 PATCH 或本机 UI 修改 `pointer_policy`/`theme_mode` 时，设置变更审计可记录过时旧值；偏好保存失败提前返回时，已落盘配置字段亦无变更行
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:556`
- 问题：`previousPointer`/`previousTheme` 在 `runtime.updateConfig` 存储事务之前读取，保存与审计用该快照（`open_api_controller.kt:633`、`open_api_controller.kt:651`）。两次并发单字段 PATCH 可先后读到同一旧值并各自写审计，第二条旧值错误。且指针/主题保存失败在审计循环前返回（`open_api_controller.kt:634`、`open_api_controller.kt:639`），已提交的配置字段变更无 `appendSettingChange` 行，仅剩 HTTP 层通用审计行。
- 建议：偏好存储层提供锁内读-改-写并返回真实旧值（与本机 UI 保存路径共用同一临界区），审计使用该返回值；保存失败路径对已提交配置仍补写变更审计。

## 结论

- 前轮 finding 复核（以 diff/代码为准）：
    - t0147_code_f0001 已消除：捕获前与捕获成功后双检锁屏/密码画面，命中丢弃字节返回类型化失败（`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:248`、`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:253`）。
    - t0147_code_f0002 已消除：`@编号` 缺签名即判陈旧（`src/app/src/main/java/com/aiou/agent/agent/observation_models.kt:146`）；引用签名覆盖全部编号元素完整属性（`src/app/src/main/java/com/aiou/agent/agent/observation_models.kt:116`）；效应执行前在执行槽内复核签名（`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:902`）。
    - t0147_code_f0003 已消除：端点路径汇总精确/折叠/词缀/前缀全部可交互匹配并按索引去重，多于一项即歧义（`src/app/src/main/java/com/aiou/agent/agent/observation_models.kt:240`）。
    - t0147_code_f0004 已消除：限定 `aiou://`、解析并限定具体接收组件、按作用域校验接收包、经主机效应门禁启动并等待其进入前台（`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:349`、`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:360`、`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:371`）。
    - t0147_code_f0005 已消除：条数校验与写入在同一存储锁内完成（`src/app/src/main/java/com/aiou/agent/agent/local_agent_store.kt:67`）。
    - t0147_code_f0006 已消除：普通设置校验与 VLM 就绪分离（`src/app/src/main/java/com/aiou/agent/agent/agent_config.kt:83`）；`api_port` 仅接受 JSON 整数并经范围校验（`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:550`）。
    - t0147_code_f0007 修不彻底（仅残留 minor）：监听动作已归属单个响应并在连接收尾后执行，断开/写失败不跳过同步（`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:256`、`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:266`）；配置字段旧值已在存储锁内捕获（`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:564`）。残留 pointer/theme 审计旧值锁外读取，转新 minor t0147_code_f0014。
    - t0147_code_f0008 已消除：落盘前预绑新端口，占用返回 409（`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:614`）；管理器新监听启动成功后才停旧监听（`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:433`）。
    - t0147_code_f0009 已消除：LAN 导出剔除模型配置、HID/Token、记录与监听/安全/身份字段（`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:424`）。
    - t0147_code_f0010 已消除：导入锁内合并保留本机凭据、记录、身份、安全与监听设置，校验通过才持久化（`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:439`、`src/app/src/main/java/com/aiou/agent/agent/local_agent_store.kt:96`）。
    - t0147_code_f0011 已消除：清理领取主机执行槽（`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:728`）；删除结果经 FutureTask 确认，失败上抛并按实存重建统计（`src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:339`）。
    - t0147_code_f0012 已消除：触发收音前注册等待者并绑定捕获轮次 token，终态按 token 送达，等待资源在各退出路径释放（`src/app/src/main/java/com/aiou/agent/agent/voice_transcript_tracker.kt:28`、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1820`）。
    - t0147_code_f0013 已消除：读取在共享文件锁内取一致快照，只保留尾部 limit 行并仅解析尾部（`src/app/src/main/java/com/aiou/agent/api/api_audit_log.kt:77`）。
- 本轮新发现：1 条（t0147_code_f0014，minor）
- 未进表的提示：`open_api_controller.kt` 1224 行、`standalone_agent_host.kt` 2581 行、`standalone_open_api_runtime.kt` 692 行、`peripheral_actuator.kt` 537 行、`voice_dialog_coordinator.kt` 656 行，本 task 仍有净增，规模提示不阻断；`patchSettings` 手算圈复杂度仍 >15，建议后续拆分校验与监听编排。提示：bridge 就绪响应的 `lights` 未同步 VLM 不适用口径（`all_ready` 以条目计、模型灯仍由原报告计），但 `vlm_applicable` 与条目 `applicable` 标志可供客户端判定，未单列 finding。本轮仅静态审查，未运行 gradle/pytest 等测试套件，测试执行状态以实施侧 test_cmd 门禁为准。
- 总体判断：PASS。前轮 critical/important 主体缺陷均已在代码层消除，无未解决阻断项；仅剩 minor t0147_code_f0014。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。查询参数边界、捕获前/后密码与锁屏双检、错误分支不携字节均有代码证据（`standalone_open_api_runtime.kt:245`、`open_api_controller.kt:765`）。
- AC-0002：TICK-VALID，re_verified。应用按作用域过滤、设备字段取系统真实来源、就绪复用端侧诊断、审计尾部读取且路径剥查询（`standalone_open_api_runtime.kt:268`、`standalone_open_api_runtime.kt:197`、`api_audit_log.kt:77`）。
- AC-0003：TICK-VALID，re_verified。多匹配汇总歧义、签名陈旧拒绝、效应前复核、wait 分片查急停、深链接收方限定与前台回读均成立（`observation_models.kt:240`、`standalone_agent_host.kt:902`、`peripheral_actuator.kt:511`、`standalone_open_api_runtime.kt:371`）。
- AC-0004：TICK-VALID，re_verified。记忆锁内配额校验、键值上界、剪贴板敏感标记且审计仅记动作（`local_agent_store.kt:67`、`standalone_open_api_runtime.kt:401`）。
- AC-0005：TICK-VALID，re_verified。设置校验分离 VLM、端口严格整数与预绑冲突拒绝、停服归属响应收尾（`agent_config.kt:83`、`open_api_controller.kt:550`、`open_api_http.kt:266`）；残留仅 pointer/theme 审计旧值精度，见 f0014，不影响本条字段行为。
- AC-0006：TICK-VALID，re_verified。导出剔除凭据、导入锁内合并保留目标现状、清理领槽且失败上抛（`standalone_open_api_runtime.kt:424`、`standalone_open_api_runtime.kt:439`、`standalone_agent_host.kt:728`）。
- AC-0007：TICK-VALID，re_verified。轮次 token 绑定等待与终态、超时释放等待者；bridge 路由前置 501（`voice_transcript_tracker.kt:28`、`open_api_controller.kt:98`）。
- AC-0008：TICK-VALID，trust_prior。依赖已入库真机证据：720×1600 可解码 JPEG 与响应头、电量/机型、备份往返及旧签名 409 回执齐备（`docs/tasks/t0147_api_full_surface/evidence/README.md`）。

coverage = 7 / 8

verdict: PASS
