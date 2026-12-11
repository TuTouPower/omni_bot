# Task review t0183（reviewer_focus: 测试）

- task：`t0183_optional_files_contacts_sms_capabilities`
- spec：`docs/tasks/t0183_optional_files_contacts_sms_capabilities/task.md`
- diff_anchor：`4b33c91dd79341def45b8f5154c52488140a9cfe`
- target：`git diff 4b33c91dd79341def45b8f5154c52488140a9cfe`
- round：1
- reviewed_at：2026-12-12T06:30:34+08:00

reviewed_scope: 324accf7aa27543f

## Findings

### t0183_test_f0001 - 通讯录宿主测试不断言姓名与号码值，号码检索与 selection 正确性无覆盖

- 严重度：important
- 锚点：AC-0003；通讯录已授权时返回姓名与号码条目，并支持按姓名或号码检索
- 位置：`src/app/src/test/java/com/obot/app/agent/standalone_agent_host_files_test.kt:219`（`contacts query gates search and pagination`）、同文件 `:34`（`FakeContactsProvider`）、`src/app/src/test/java/com/obot/app/api/api_full_surface_test.kt:298`（`SurfaceRuntime.queryContacts`）、同文件 `:1065`（controller 用例）
- 问题：宿主层只断言 `total` 与数组长度（3/2/1），姓名/号码字段值零断言；controller 层「张三」断言来自 stub 硬编码返回，该 stub 完全忽略 `query/limit/offset` 参数。按号码检索无任何用例。且 `FakeContactsProvider.query` 只取 `selectionArgs` 首项 `trim('%')` 后按姓名或号码过滤，完全忽略生产传入的 `selection` 字符串：生产把姓名/号码写反、删去号码 `LIKE` 子句、或漏写 `%` 通配符，现有测试仍全绿。失败场景：`queryContacts` 返回字段互换或按号码检索失效时，AC-0003 的核心可观察行为错误却无测试判红。
- 建议：宿主层补字段值断言（全量首条与过滤后条目、分页页条目的姓名/号码精确值），补号码词检索用例；替身记录并断言 `selection` 同时含姓名与号码两列（或按 `selection` 列过滤），使列写错可判红。

### t0183_test_f0002 - AC-0006 审计脱敏与新权限状态回读无新端点级测试

- 严重度：important
- 锚点：AC-0006；状态查询可回读三类能力授予状态，审计日志不含短信正文与完整号码。上下文区测试策略亦明列「审计脱敏」
- 位置：`src/app/src/test/java/com/obot/app/api/permission_framework_test.kt:116`（`statuses` 仅断言媒体两项）
- 问题：`PermissionRegistry.specs` 新增三 id 有列表断言，但 `statuses` 的 granted 回读只对 `media_images`/`media_video` 断言，`files_all`/`contacts_read`/`sms_read` 的 granted 正反值零断言，真实状态视图全链路无用例。审计方面无任何用例驱动新端点后回读审计文件：通讯录的 `query` 参数可携带完整号码，通用审计路径去 query 的处理若回归，既有剪贴板/超限请求体审计用例不发敏感 query，仍全绿。失败场景：状态视图对新能力恒回未授予、或审计行泄漏检索号码/短信正文时无测试判红。
- 建议：在 `PermissionFrameworkTest` 补三新 id 的 granted 正反断言；按既有审计用例模式在服务器层驱动短信与通讯录端点（通讯录查询词用完整号码），断言审计文件不含短信正文与完整号码、且含路径与状态。

### t0183_test_f0003 - 短信宿主测试不断言时间字段

- 严重度：minor
- 锚点：AC-0004；返回发件人、时间与正文条目
- 位置：`src/app/src/test/java/com/obot/app/agent/standalone_agent_host_files_test.kt:242`（`sms query gates and paginates in provider order`）
- 问题：宿主层断言了发件人与正文值、总数与分页长度，但 `date_ms` 零断言（替身三行日期互不相同）；生产误填零或错列时不判红。gate 与分页主体已承重，故 minor。
- 建议：断言首条 `date_ms` 为替身最新行日期、第二页条目日期亦精确匹配。

### t0183_test_f0004 - 分页上限钳制与文件列表 limit 无覆盖

- 严重度：minor
- 锚点：AC-0003、AC-0004；支持分页上限
- 位置：`src/app/src/test/java/com/obot/app/agent/standalone_agent_host_files_test.kt:219`、同文件 `:242`；生产钳制位于 `src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:2308`、`:2429`、`:2479`
- 问题：用例只用小 `limit`（2/50/100）验证切片，超上限钳制（通讯录/短信 200、文件列表 500）无用例，回执中的 `limit` 钳制值零断言；文件列表 `limit` 参数亦无分页断言。切片逻辑本身已承重，故 minor。
- 建议：宿主层各补一次超限 `limit` 调用，断言回执 `limit` 字段被钳制到上限。

### t0183_test_f0005 - 文件双根的组合分支未钉住

- 严重度：minor
- 锚点：AC-0002；App 下载目录与公共目录的读写在授权口径下正确分流
- 位置：`src/app/src/test/java/com/obot/app/agent/standalone_agent_host_files_test.kt:116`（`setUp` 恒置 `externalStorageManagerChecker = { true }`）、同文件 `:173`（`public root requires all files access for list and read`）、同文件 `:196`（`write app file lands in app download dir and rejects bad names`）
- 问题：App 根免权的分流方向无用例钉住（`setUp` 恒真，生产若误对 App 根加所有文件访问门禁仍全绿）；公共根在授予后只有列表 Ready 用例，直读 Found 无宿主用例；`writeAppFile` 的回读走直读 `File` 而非经直读端点实现，写后读一致只验到文件落盘、未验到同一读路径。主干的列表/直读/穿越/缺权已有真实覆盖，故 minor。
- 建议：补 `checker = { false }` 时 App 根列表与直读仍 Ready、公共根授予后直读 Found 且内容一致、`writeAppFile` 后经直读实现回读一致三组断言。

## 结论

- 改测方向复核：无迁就实现改测。唯一既有断言修改在 `src/app/src/test/java/com/obot/app/api/permission_framework_test.kt:104`，由「全部运行时弹窗」改为过滤 `files_all` 后断言——AC-0005 新增 `special_settings` 条目使旧前提失效，且同用例新增该条目授权类型与目标页的精确断言，不构成弱化。其余既有测试文件均为接口扩展所需的替身补齐或纯新增用例，无删测试、无删断言。危险模式扫描（恒真断言、删/反转 expect、注释断言、弱化断言、skip/only、静默错误抑制、阈值掩盖、条件跳过）：本 diff 新增与修改测试无命中；既有真实产物条件跳过非本 diff 引入。宿主替身位于内容提供方与文件系统系统边界并驱动生产查询/路径校验，不冒充被测判定逻辑本身；缺权与穿越断言在宿主层真实承重（替身有数据/文件存在时仍回缺权与结构化拒绝）。
- 本轮新发现：5 条（important 2，minor 3）
- 未进表的提示：状态视图真实 granted 判定与文件门禁所用 checker 口径是否一致属实现轴复核范围，本轴仅登记其无测试钉住（见 f0002）；穿越变体（绝对路径、编码、符号链接）可后续补充，不作本轮 blocking。
- 总体判断：宿主替身边界合规、缺权/穿越/分页切片承重、既有文件上传回归断言保留，但 AC-0003 字段值与号码检索、AC-0006 审计脱敏与状态回读无可信测试支撑，FAIL。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。重跑 `pytest tests/unit/test_verify_apk_flavors.py -q` 为 7 passed；门禁脚本新增三权限子集与写权限版本上限检查，夹具含三新权限与上限值，合并清单声明一致。
- AC-0002：TICK-VALID，re_verified。定向重跑宿主文件测试通过；真实文件根上断言列表/直读内容、两种穿越路径结构化拒绝、公共根缺权与 App 写入落盘回读一致（组合缺口见 f0005，minor）。
- AC-0003：TICK-VOID，re_verified。宿主层仅断言总数与长度、姓名号码值无断言、号码检索零用例且替身忽略 selection，controller 姓名断言为硬编码 stub 回显，见 f0001。
- AC-0004：TICK-VALID，re_verified。宿主层真实提供方替身驱动生产查询，断言缺权、总数、发件人与正文值及分页长度，定向重跑通过；时间字段未断言见 f0003（minor）。
- AC-0005：TICK-VALID，re_verified。宿主层替身有数据、公共文件存在时缺权仍回缺权结构且不执行能力，controller 公共写入缺权短路回 403，框架测试断言 `files_all` 为 `special_settings` 且目标为所有文件访问页，三类均经同一缺权结构。
- AC-0006：TICK-VOID，re_verified。注册表列表有断言，但新三 id 的 granted 回读零断言、审计脱敏零新端点用例，见 f0002。
- AC-0007：TICK-VALID，re_verified。既有文件上传两组用例原样保留，定向重跑含该组用例的类与既有媒体存储上传测试类均通过，授予态公共写入断言保留 `content_uri` 回执字段。

coverage = 7 / 7

verdict: FAIL

## Round 2 (2026-12-12T06:46:39+08:00)

reviewed_scope: 8ce4318645f111e8

## 本轮 Findings

### t0183_test_f0006 - 通讯录与短信权限的授予态回读未显式断言

- 严重度：minor
- 锚点：AC-0006；状态查询可回读三类能力授予状态
- 位置：`src/app/src/test/java/com/obot/app/api/standalone_runtime_permission_test.kt:43`（仅 `files_all` 真实运行时用例）、`src/app/src/test/java/com/obot/app/api/permission_framework_test.kt:116`（`statuses` 仅断言媒体两项）
- 问题：审计脱敏已由真实服务端落盘用例钉住，`files_all` 的特殊授予判定已有真实运行时用例；但 `contacts_read`/`sms_read` 的 `spec.permissions` 精确值、`authTarget` 与 granted 正反回读无显式断言，现覆盖靠规格 id 精确列表、通用状态机制（媒体项已验）与缺权回路组合推导。两 spec 权限列写错或状态项被过滤时无测试判红。属显式性残余，不阻断。
- 建议：框架用例补两 spec 的权限列与目标精确断言及授予态正反值，或运行时用例补授予两项运行时权限后的状态回读断言。

## 结论

- 前轮 finding 复核：`t0183_test_f0001` 已消除——宿主用例补姓名/号码字段值精确断言与按号码检索用例（`src/app/src/test/java/com/obot/app/agent/standalone_agent_host_files_test.kt:253`），假提供者改为按 `selection` 声明列逐条匹配参数，删号码子句或写错列均可判红。`t0183_test_f0002` 已消除主体——审计用例走真实 HTTP 服务端与真实审计文件落盘并回读断言（`src/app/src/test/java/com/obot/app/api/api_full_surface_test.kt:1090`），`files_all` 授予态经真实运行时状态视图断言；残余显式断言缺口转本轮 f0006（minor）。`t0183_test_f0003` 已消除——短信首条 `date_ms` 精确断言（同文件 `:286`）。`t0183_test_f0004` 已消除——通讯录超限钳制与文件列表总数/截断标记均有断言（同文件 `:294`）。`t0183_test_f0005` 已消除——补 App 根免权分流、公共根授予直读与写后经读路径回读组合用例（同文件 `:312`、`:338`）。
- 改测方向复核：无。本轮对既有测试的改动均为强化（假提供者由仅读参数改为按声明列匹配属收紧而非迁就实现；其余为纯新增用例），无删断言、无反转预期、无换形式弱化。
- 本轮新发现：1 条（minor 1；前轮 5 条复核关闭）
- 未进表的提示：短信超限钳制未单独断言（通讯录已断言、同一钳制模式）；控制器层 Failed 到 500 的映射无用例（宿主层 Failed 已断言、密封分支编译期穷尽）；假提供者对通配符位置与排序仍简化，可后续增强。
- 总体判断：前轮两条 important 均已真实修复且定向重跑全绿，仅余一条 minor 显式断言残余，PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。本轮重跑清单门禁单文件 7 passed，脚本三权限子集与写权限上限检查及合并清单声明一致。
- AC-0002：TICK-VALID，re_verified。定向重跑宿主文件测试类 12 项全过，含双根分流、公共授予直读、写后经读路径回读、穿越拒绝与列表总数/截断断言。
- AC-0003：TICK-VALID，re_verified。宿主层已断言姓名/号码字段值、按号码检索身份与分页钳制，假提供者按声明列匹配使列回归可判红，定向重跑通过。
- AC-0004：TICK-VALID，re_verified。宿主层断言发件人、正文与时间字段值及分页长度，定向重跑通过。
- AC-0005：TICK-VALID，re_verified。缺权承重断言随本轮重跑通过，`files_all` 特殊设置类型与目标页、公共写入缺权短路均有断言。
- AC-0006：TICK-VALID，re_verified。真实服务端审计落盘用例断言查询号码与短信正文不入审计文件，含本用例的控制器测试类 44 项重跑通过；三权限注册列表与 `files_all` 授予回读有断言，`contacts_read`/`sms_read` 显式授予断言残余见 f0006（minor）。
- AC-0007：TICK-VALID，re_verified。既有文件上传用例保留，含该组用例的测试类本轮重跑 44 项通过，公共写入授予态回执字段断言保留。

coverage = 7 / 7

verdict: PASS

## Round 3 (2026-12-12T06:51:26+08:00)

reviewed_scope: b5aa05d2fbc28bda

## 本轮 Findings

本轮无新 finding。

## 结论

- 前轮 finding 复核：`t0183_test_f0006` 已消除——新增运行时状态用例（`src/app/src/test/java/com/obot/app/api/standalone_runtime_permission_test.kt:61`）对 `contacts_read`/`sms_read` 先显式断言未授予态为 false 且 `permissions` 列精确匹配，再经真实授予翻转后断言 granted 为 true 且权限列仍精确匹配；授予判定走生产运行时经系统授予状态的真实判定路径，未注入恒真替身冒充，权限列写错或状态项缺失均可判红；`files_all` 正值分支已由前轮运行时用例承重。
- 改测方向复核：无。本轮为纯新增用例并强化宿主通讯录夹具（空号码行不计总数、不占分页名额），无删断言、无反转预期、无换形式弱化；危险模式扫描无新命中（无恒真、无跳过独占、无静默抑制新增）。
- 本轮新发现：0 条
- 未进表的提示：`files_all` 的 granted=false 分支与 `contacts_read`/`sms_read` 的 `authTarget` 仍未显式断言，可后续补充，不阻断；运行时状态用例中将外部存储检查器置为 false 后未在 finally 还原，现各相关用例均在使用前自设该值、无交叉污染，调整顺序前建议补还原。
- 总体判断：f0006 真修且承重确认，无新 blocking，PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。本轮重跑清单门禁单文件 7 passed，脚本与合并清单声明一致。
- AC-0002：TICK-VALID，re_verified。本轮重跑宿主文件测试类 12 项全过，双根分流、授予直读、写后回读与穿越拒绝断言保持。
- AC-0003：TICK-VALID，re_verified。宿主层姓名/号码值、号码检索与空号码行不计总数不占名额断言随本轮重跑通过。
- AC-0004：TICK-VALID，re_verified。宿主层发件人、时间与正文值及分页断言随本轮重跑通过。
- AC-0005：TICK-VALID，re_verified。缺权承重与 `files_all` 特殊设置断言随本轮重跑通过。
- AC-0006：TICK-VALID，re_verified。运行时状态用例显式断言三权限中通讯录/短信授予态正反值与权限列，`files_all` 正值由同类用例承重，审计脱敏服务端落盘用例随控制器类 44 项本轮重跑通过。
- AC-0007：TICK-VALID，re_verified。既有上传回归随控制器类本轮重跑 44 项通过，回执字段断言保留。

coverage = 7 / 7

verdict: PASS
