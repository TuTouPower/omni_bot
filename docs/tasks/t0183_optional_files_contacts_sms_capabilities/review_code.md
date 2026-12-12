# Task review t0183（reviewer_focus: 代码）

- task：`t0183_optional_files_contacts_sms_capabilities`
- spec：`docs/tasks/t0183_optional_files_contacts_sms_capabilities/task.md`
- diff_anchor：`4b33c91dd79341def45b8f5154c52488140a9cfe`
- target：`git diff 4b33c91dd79341def45b8f5154c52488140a9cfe`
- round：1
- reviewed_at：2026-12-12T06:32:16+08:00

reviewed_scope: 324accf7aa27543f

## Findings

### t0183_code_f0001 - files_all 授予状态经 checkSelfPermission 判定恒为未授予，与执行门禁口径不一致

- 严重度：important
- 锚点：AC-0006（状态查询可回读其授予状态）；AC-0005 拉起短路语义
- 位置：`src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:269-285`；注册表 `src/app/src/main/java/com/obot/app/api/permission_framework.kt:110-118`
- 问题：状态视图与按需拉起的 granted 谓词对全部权限统一用 `checkSelfPermission(permission) == PERMISSION_GRANTED`，但 `MANAGE_EXTERNAL_STORAGE` 是特殊设置页授予的 appop 类权限，授予态须以 `Environment.isExternalStorageManager()` 判定（执行门禁正是这样做的：`standalone_agent_host.kt:185`、`standalone_open_api_runtime.kt:328-329`）。后果：用户在所有文件访问页授予后，目录列举/直读/公共写入已放行（执行门禁为真），但 `GET /v1/permissions` 中 `files_all.granted` 仍恒为 `false`，且再次 `POST /v1/permissions/request {files_all}` 永不返回 `AlreadyGranted`、重复拉起设置页。同一运行时内同一授予态存在两套判定来源，状态视图不可回读。
- 建议：在 `StandaloneOpenApiRuntime` 两处 granted 谓词中对 `MANAGE_EXTERNAL_STORAGE` 特判走 `externalStorageManagerChecker()`（或经 `isAllFilesAccessGranted()`），与执行门禁同源；注册表其余条目不变。

### t0183_code_f0002 - 目录列表对符号链接条目跟随并回显根外规范化路径与元数据

- 严重度：important
- 锚点：AC-0002（越界路径结构化拒绝，不泄漏目录外文件）
- 位置：`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:2283-2286`、`standalone_agent_host.kt:2310-2318`
- 问题：`listManagedFiles` 构建 entries 时对每个子项直接取 `child.isDirectory/isFile/length()/lastModified()`（均跟随符号链接），且 `relativeManagedPath` 以 `canonicalPath.removePrefix(root)` 生成 path 字段——根外目标 removePrefix 不命中，整条根外规范化绝对路径被拼进 `path`（如 `app/storage/emulated/0/...`）。场景：受控根内存放指向根外文件/目录的符号链接（可由本机其他主体植入）时，列表即泄漏该根外目标的路径、类型、大小与修改时间。直读路径本身有 canonical 根内校验兜底（`standalone_agent_host.kt:2276-2280`），内容不泄漏，但列表层边界不成立；指向根内的链接则 path 字段变成目标路径而非链接位置，回执语义亦不一致。
- 建议：生成 entries 前对子项做 canonical 根内校验，根外者不跟随（省略条目或仅按链接本身以 NOFOLLOW 语义回 name）；path 字段由子项相对根的路径计算，不使用 canonical 全路径回退拼接。

### t0183_code_f0003 - writeAppFile 直写目标文件：跟随预置符号链接且失败覆写销毁上一版文件

- 严重度：important
- 锚点：AC-0002（写入 App 下载目录可回读一致）；行为缺陷（数据丢失）
- 位置：`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:2380-2394`、`standalone_agent_host.kt:2402-2412`
- 问题：目标为 `File(appDir, name)` 后直接 `outputStream()` 写入，无规范化/符号链接校验：(1) 同名预置符号链接指向根外文件时写入跟随链接截断并覆写根外文件（局域网调用方仅控制内容与文件名，前提是本机主体在 App 目录植入链接；经本 API 自身无法创建链接）；(2) 更直接的路径：先成功写入 `note.txt` v1，再以声明长度与实际 body 不一致（或超时）写同名文件——`outputStream()` 打开即截断原文件，失败分支 `target.delete()` 将 v1 一并删除。公共目录上传走 MediaStore 新建 pending 条目，失败只删 pending、不伤存量；本实现把不存在的失败后果变成了存量丢失。
- 建议：同目录临时文件落盘（create-new）后校验长度再原子重命名替换目标；替换前校验目标不是符号链接（或以 rename 覆盖链接本身）。失败只清理临时文件。

### t0183_code_f0004 - 通讯录/短信查询全量物化后内存分页，limit 上限不构成资源上限

- 严重度：minor
- 锚点：行为缺陷（性能与资源；AC-0003/AC-0004 对外分页语义本身成立）
- 位置：`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:2439-2456`、`standalone_agent_host.kt:2481-2504`
- 问题：两处查询均先把全部行（含全部短信正文、全部号码）收集进内存列表，再 `drop(offset).take(cappedLimit)`。请求 `limit=1` 时仍遍历全部游标并同时持有全部正文字符串；上限 200 只约束回执条数，不约束读取量与峰值内存。收件箱/通讯录规模大时延迟与内存随总量线性增长，分页上限的资源保护落空。
- 建议：先以 COUNT 或游标计数取 total，再在游标迭代中只保留 offset..offset+limit 窗口内的行（或用支持 LIMIT/OFFSET 的排序表达式下推）。

### t0183_code_f0005 - app 根直读遇 SecurityException 误报 files_all 缺权

- 严重度：minor
- 锚点：行为缺陷（误导性缺权回执）
- 位置：`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:2348-2354`
- 问题：`readManagedFile` 捕获 `SecurityException` 时无条件返回 `Missing("files_all")`。app 根按设计免系统权限（`standalone_agent_host.kt:2338` 仅 public 根查 checker），该根文件不可读时回 403 `PERMISSION_REQUIRED` 且附「请到所有文件访问页授予」的 remediation，与根归属矛盾，调用方将走错误的授权流程；其余异常又统一吞成 NotFound。
- 建议：SecurityException 仅在 public 根映射 Missing（或映射为通用读失败错误），app 根按读失败/不存在语义返回并保留可区分的错误码。

### t0183_code_f0006 - 列表 listFiles 与查询游标为 null 时吞错回空，冒充无数据

- 严重度：minor
- 锚点：行为缺陷（错误处理）；与 AC-0005「不以空列表冒充无数据」的原则冲突面
- 位置：`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:2310`、`standalone_agent_host.kt:2440-2454`、`standalone_agent_host.kt:2482-2494`
- 问题：`dir.listFiles().orEmpty()` 在目录不可读（权限/IO 错误，返回 null）时回 Ready 空条目；通讯录/短信 `contentResolver.query(...)?.use` 在游标为 null 时回 Ready 且 total=0。失败与真实空数据在回执上不可区分，代理会得出「无文件/无联系人」的错误结论。
- 建议：null 视为查询失败走错误路径（文件列表与 contacts/sms 结果类型各补 Error 变体或在控制器层映射类型化错误），空目录/空结果仅在查询真正成功且无行时返回。

### t0183_code_f0007 - 文件列表截断至 500 条无 total/截断标记，静默不完整

- 严重度：minor
- 锚点：行为缺陷（回执完整性）
- 位置：`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:2308-2310`、`standalone_agent_host.kt:2320-2326`
- 问题：列表按名排序后 `take(capped)`（上限 500），回执只有 entries 数组，无总数与是否截断的标记。根目录超过 500 条时调用方无法得知列表不完整，也无法翻页（该端点无 offset 参数）。
- 建议：回执补 `total` 与截断标记（或补 offset 参数支持翻页），至少让截断可观测。

## 结论

- 本轮新发现：7 条（important 3，minor 4）
- 未进表的提示：文件过大（按降级规则只在此列示）——`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt` 3196 行（本 task 净增 285）、`src/app/src/main/java/com/obot/app/api/open_api_controller.kt` 1609 行（净增 88）、`src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt` 777 行（净增 23）、`src/app/src/test/java/com/obot/app/api/api_full_surface_test.kt` 1571 行（净增 191）；圈复杂度手算：新函数均 \<15，`writeAppFile` 约 13（≥10 提示段，建议后续随 f0003 修复一并拆分临时文件写入子流程）；范围外观察：设置页 Intent 未带 package 数据（`standalone_open_api_runtime.kt:292-296`），spec 上下文已声明「系统特殊设置页呈现」有意不测、只断言目标标识，故不进 finding，留待真机走查确认不带 data 的 per-app Intent 在目标系统版本可用；已正面核实无缺口的部分——缺权不泄漏存在性（list/read 均在 exists 检查前判权，denied 时根内存在与否同回 403；contacts/sms 判权在查询前）、审计脱敏（HTTP 层审计仅 method/路径去 query/状态/字节/耗时，见 `open_api_http.kt:318-325` 与 `api_audit_log.kt:98-99`，新代码无正文/号码进日志）、穿越主路径（URL 解码后 canonical 根内校验含同级前缀防护 `standalone_agent_host.kt:2277`）、直读流由 HTTP 层 `use` 关闭（`open_api_http.kt:409`）、通讯录检索参数走 selectionArgs 无注入面。残余风险：canonical 校验与开流之间存在符号链接竞态窗口，须本机主体在窗口内换链才能利用，局域网调用方经本 API 无法植入链接，记此备查不另立 finding。
- 总体判断：FAIL。f0001 使 AC-0006 的状态回读条款不成立，f0002/f0003 使 AC-0002 的目录外不泄漏/写入一致性条款不完整；其余 AC 条款实现与回执成立。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`AndroidManifest.xml:33-41` 含 MANAGE/READ_CONTACTS/READ_SMS 且 WRITE_EXTERNAL_STORAGE 上限 29、READ_EXTERNAL_STORAGE 上限 32；定向重跑 `tests/unit/test_verify_apk_flavors.py` 7 passed。
- AC-0002：TICK-VOID，re_verified。主路径（列表/直读/写 App 与公共 Download 回读一致、`..` 越界 400）经重跑 `StandaloneAgentHostFilesTest` 5 项与 `ApiFullSurfaceTest` 43 项验证成立，但 f0002 符号链接条目泄漏根外路径与元数据、f0003 写路径跟随链接且失败销毁存量，使「不泄漏目录外文件」条款不完整，打勾作废。
- AC-0003：TICK-VALID，re_verified。`standalone_agent_host.kt:2418-2467` 判权后按姓名/号码 LIKE 参数化检索、limit 上限 200 与 offset 分页；重跑宿主层通讯录用例通过。
- AC-0004：TICK-VALID，re_verified。`standalone_agent_host.kt:2469-2513` 判权后返回收件箱发件人/时间/正文并分页上限 200；重跑宿主层短信用例通过，正文未进审计见结论段核实。
- AC-0005：TICK-VALID，re_verified。三类能力未授时均在执行前返回统一缺权结构（`files_all` 为 special_settings 且目标为所有文件访问页，见 `permission_framework.kt:110-118` 与控制器、宿主各 Missing 分支），不以空列表冒充；重跑两类 JVM 用例覆盖该矩阵通过。
- AC-0006：TICK-VOID，re_verified。三类已注册入状态视图且审计不含短信正文与完整号码（核实通过），但 `files_all` 状态经 checkSelfPermission 判定恒 false（f0001），授予后状态查询不可回读，打勾作废。
- AC-0007：TICK-VALID，re_verified。已授权路径下 `POST /v1/files` 公共写入回执字段与既有结构一致（`open_api_controller.kt:1191-1199`，`uploadFile` 主体未改），重跑 `ApiFullSurfaceTest` 43 项通过；未授权时先回 403 缺权结构为本 task 范围与 AC-0005 明示口径，非该条回执结构回归。

coverage = 7 / 7

verdict: FAIL

## Round 2 (2026-12-12T06:46:12+08:00)

reviewed_scope: 8ce4318645f111e8

## Findings

### t0183_code_f0008 - 通讯录窗口分页中空号码行占名额且计入 total

- 严重度：minor
- 锚点：行为缺陷（AC-0003 分页语义边角）
- 位置：`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:2486-2496`
- 问题：游标窗口逻辑中 `taken++` 在空号码过滤之前递增，且 `total` 取游标原始行数。provider 返回含空号码行（Phone 行号码异常为空）时，空行占用窗口名额使本页条目少于 limit、后续页可达条目被推迟，同时 total 大于实际可返回条目口径。Round 1 实现是先过滤空号码再计数分页，本项为修复窗口化后引入的口径回退；短信路径无此过滤、可达性不受影响。
- 建议：taken 只计非空号码行；total 若需与条目口径一致，另行仅计数非空行（不留存行对象）或在回执注明 raw 行数口径。

### t0183_code_f0009 - writeAppFile 圈复杂度达阈值且与 uploadFile 校验/拷贝逻辑重复

- 严重度：minor
- 锚点：行为缺陷（圈复杂度标准 CC≥15；DRY 重复已造成分叉）
- 位置：`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:2382-2452`
- 问题：手算 McCabe 约 20（基数 1 + if 7 + 短路 `||` 6 + catch 3 + when 臂 4，含 any 谓词内 `||` 约 21），达本 task 新函数 ≥15 的 minor 阈值；其文件名校验、单槽与拷贝失败映射与既有 `uploadFile` 大段同形重复——Round 1 的 f0003 正是两处失败语义分叉的实例，再改一处漏一处的风险仍在。
- 建议：抽取共享的文件名校验与流拷贝结果映射（校验失败码/超时码），`writeAppFile` 只保留临时文件落盘与原子重命名差异路径，同时降复杂度与重复面。

## 结论

- 前轮 finding 复核（以当前 diff 为准）：
    - f0001：已消除。MANAGE 授予判定已抽为单一 `permissionGranted()` 谓词并在状态视图与拉起短路两处同源使用，MANAGE 走 `externalStorageManagerChecker()`（`standalone_open_api_runtime.kt:270-291`），与执行门禁 `isAllFilesAccessGranted()` 同源；重跑含新增 files_all 状态用例的 `StandaloneRuntimePermissionTest` 4 项通过。
    - f0002：已消除。列表先以 canonical 根内校验过滤子项、根外链接整条省略，path 字段改为 `baseRel/child.name` 不再回退拼接 canonical 全路径（`standalone_agent_host.kt:2311-2332`）。
    - f0003：已消除。改为同目录临时文件落盘、长度校验后 ATOMIC_MOVE 原子重命名替换（rename 替换链接本身不跟随），EMPTY/不完整/异常失败只删临时文件不触及目标（`standalone_agent_host.kt:2408-2451`）。
    - f0004：主体已消除。通讯录/短信均改游标窗口迭代（仅保留 offset..offset+limit 窗口、total 取游标 count），不再全量留存正文/号码（`standalone_agent_host.kt:2485-2506`、`2528-2550`）；空号码行边角另见本轮 f0008。
    - f0005：已消除。SecurityException 按根分流——public 根映射 Missing、app 根映射 InvalidPath 不再误导授权流（`standalone_agent_host.kt:2366-2372`）；generic Exception 仍归一为 NotFound 的残余口径无实际触发面，列入未进表提示不另立条目。
    - f0006：已消除。三类结果类型各补 `Failed` 变体，目录不可读与双查询游标为 null 均走 Failed，控制器映射 500 类型化错误（`standalone_agent_host.kt:2309-2310`、`2483`、`2526`；`open_api_controller.kt:1220`、`1248`、`1259`）。
    - f0007：已消除（达建议下限）。回执补 `total`（过滤后条目数）与 `truncated`（`standalone_agent_host.kt:2339-2340`），截断已可观测；端点仍无 offset，超出 500 的条目靠直读路径按名访问，与本条建议的最小修复一致。
- 本轮新发现：2 条（均为 minor，不阻断）
- 未进表的提示：文件过大继续按降级规则只在此列示——`standalone_agent_host.kt` 3596 行、`open_api_controller.kt` 1733 行、`standalone_open_api_runtime.kt` 843 行（本轮净增后达 800 行阈值）、`api_full_surface_test.kt` 1868 行；范围外观察：新回执字段 total/truncated 与 Failed 错误码尚未写入 guides 与双份 SKILL（纯附加字段的文档滞后，不影响既有客户端）；上传中进程崩溃可能在 app 根遗留 `.upload-*.tmp` 并出现在列表中，无清扫机制（与既有 pending 上传残留同类）；`readManagedFile` generic Exception 归一 NotFound、设置页 Intent 不带 package data 两项与 Round 1 结论一致（前者无实际触发面记此备查，后者属 spec 上下文有意不测）。
- 总体判断：PASS。前轮三条阻断项（f0001/f0002/f0003）经 diff 与重跑证据确认消除，本轮仅余 minor，不构成阻断。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`AndroidManifest.xml:33-41` 权限与版本上限口径未变；本轮重跑 `tests/unit/test_verify_apk_flavors.py` 7 passed。
- AC-0002：TICK-VALID，re_verified。列表根外链接过滤、写 App 临时文件原子替换与失败保全存量已落位（f0002/f0003 复核证据）；重跑 `StandaloneAgentHostFilesTest` 12 项与 `ApiFullSurfaceTest` 44 项通过。
- AC-0003：TICK-VALID，re_verified。通讯录判权、姓名/号码检索与游标窗口分页已落位，空号码边角仅 minor（f0008）；重跑宿主层与全表面用例通过。
- AC-0004：TICK-VALID，re_verified。短信判权后游标窗口分页、total 取游标 count，字段为发件人/时间/正文；重跑宿主层短信用例通过。
- AC-0005：TICK-VALID，re_verified。三类能力未授权仍执行前回统一缺权结构，且查询/列表失败改走 Failed 的 500 而非空列表（f0006 复核证据）；重跑授权矩阵用例通过。
- AC-0006：TICK-VALID，re_verified。`files_all` 状态经同源 checker 判定可回读授予态（f0001 复核证据，`StandaloneRuntimePermissionTest` 新增用例通过）；审计仍不记录短信正文与完整号码。
- AC-0007：TICK-VALID，re_verified。已授权公共写入回执结构与门禁口径未变，本轮仅新增 Failed 错误映射；重跑 `ApiFullSurfaceTest` 44 项通过。

coverage = 7 / 7

verdict: PASS

## Round 3 (2026-12-12T06:50:59+08:00)

reviewed_scope: b5aa05d2fbc28bda

## Findings

本轮无新发现。

## 结论

- 前轮 finding 复核（以当前 diff 与处置表为准）：
    - f0008：已消除。通讯录窗口改为先跳过空号码行再计数（`standalone_agent_host.kt:2492-2495`），空行不计 total、不占 index/taken 名额，`total` 改为非空行计数，窗口大小恰为 limit；代价是为准确 total 全量扫游标，但仍只驻留窗口行、不违背 Round 1 f0004 的驻留修复。处置表 Round 2 记「已修」与代码一致，本轮重跑 `StandaloneAgentHostFilesTest` 12 项（含中间空行夹具）通过。
    - f0009：同意遗留。`writeAppFile` 与 `uploadFile` 的校验/拷贝重复段确未在本批收口（`standalone_agent_host.kt:2382-2452` 仍为独立实现，核对与 Round 2 一致），处置表 Round 2 记「遗留 → t0185」属实：`task.py show t0185` 显示其存在（draft，标题/ slug 为文件上传校验与拷贝逻辑去重收口），其 `task.md` 背景明确引用 `t0183_code_f0009`、分叉史与「共用段抽为单一实现、行为契约不变、现有用例为基线」的收口范围，与本条建议一致。f0009 为 minor，抽取须触既有 `uploadFile` 主路径，单独立项收口合理，接受遗留；注 t0185 尚为 draft，实施前须按流程晋升并补行为 AC（不阻断本 task）。
    - 其余已关闭项无回归：状态谓词（`standalone_open_api_runtime.kt:274-290` permissionGranted 同源判定）、列表根外链接过滤与 total/truncated（`standalone_agent_host.kt:2309-2342`）、临时文件原子重命名（`:2408-2431`）、短信游标窗口与 Failed 变体均与 Round 2 复核时一致；Round 2 指纹以来自 Round 2 的增量为通讯录空行修复、运行时三权限断言强化与处置表/新立 t0185 草稿，交付面无其他漂移。
- 本轮新发现：0 条
- 未进表的提示：文件体量与 Round 2 结论一致仍超阈值（`standalone_agent_host.kt`、`open_api_controller.kt`、`standalone_open_api_runtime.kt`、`api_full_surface_test.kt`，按降级规则只在此列示）；其余范围外观察与 Round 2 一致，无新增。
- 总体判断：PASS。仅余 minor f0009 已按规则遗留至 t0185 并经核对接受，无未解决阻断项。
- 系统性 follow-up：t0185（已存在，draft；晋升实施时补行为 AC）

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。清单声明与版本上限口径自 Round 2 未变（`AndroidManifest.xml:33-41`），本轮定向 JVM 类重跑通过锁定注册表与清单相关断言。
- AC-0002：TICK-VALID，re_verified。列表过滤、双根直读与写后回读路径自 Round 2 未变，本轮重跑 `StandaloneAgentHostFilesTest` 12 项通过。
- AC-0003：TICK-VALID，re_verified。通讯录空行修复后 total/窗口口径正确（`standalone_agent_host.kt:2486-2505`），检索与上限语义保持；重跑宿主层通讯录用例通过。
- AC-0004：TICK-VALID，re_verified。短信游标窗口与 total 口径自 Round 2 未变；重跑宿主层短信用例通过。
- AC-0005：TICK-VALID，re_verified。三类未授权仍执行前回统一缺权、失败走 Failed 不冒充空数据，矩阵自 Round 2 未变；重跑授权/缺权用例通过。
- AC-0006：TICK-VALID，re_verified。files_all 状态同源回读未变（`StandaloneRuntimePermissionTest` 本轮 5 项通过），审计不含正文/完整号码的核实结论不变。
- AC-0007：TICK-VALID，re_verified。公共写入回执与门禁口径自 Round 2 未变，`uploadFile` 主路径本批未触（其去重收口已遗留 t0185）。

coverage = 7 / 7

verdict: PASS
