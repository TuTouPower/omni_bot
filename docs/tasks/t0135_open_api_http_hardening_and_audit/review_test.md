# Task review t0135（reviewer_focus: 测试）

- task：`t0135_open_api_http_hardening_and_audit`
- spec：`docs/tasks/t0135_open_api_http_hardening_and_audit/task.md`
- diff_anchor：`e75b908635d37fab3b80b2f77d318f3600715eca`
- target：`git diff e75b908635d37fab3b80b2f77d318f3600715eca`
- round：1
- reviewed_at：2026-12-09T21:31:22+08:00

reviewed_scope: 589a35cdae2e0256

## Findings

### t0135_test_f0001 - Skill 契约参数/状态码断言未与路由绑定，方法仅要求任一行含任一方法

- 严重度：important
- 锚点：AC-0010「Skill 契约测试从服务端路由派生方法/参数/状态码」
- 位置：`src/app/src/test/java/com/aiou/agent/api/open_api_skill_contract_test.kt:28-40`
- 问题：迭代虽从 `ROUTE_SPECS` 派生，但参数用全文档 `doc.contains(param)`、成功状态码用全文档 `doc.contains(successStatus)`，未绑定到该路由章节；方法断言为「任一含模板行包含任一许可方法」。已用当前文档做变异核验，以下删改后现行断言仍全绿：删 `.repo_template/skills/omni-bot-api/SKILL.md:183` 固件行「202 已开始」（文档别处 L49/L88 仍有 202）；删 `:188` 的 GET /v1/history 行（:189 DELETE 行命中任一方法）；删 `:143` swipe 示例的 `duration_ms`（:132 long_press 行仍有该词）。另 `ROUTE_SPECS` 的 params/successStatus（`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:662-666`）在生产代码中无消费方（仅测试读取），处理器实际解析的参数名漂移时本测试不能发现。405 探针本身从同一路由表派生且生产门禁真实消费 methods（`open_api_controller.kt:103-107`），此点有效；弱化在参数/状态码绑定层。
- 建议：按路由章节/邻接行验证参数与状态码（如每个路由模板行及其后固定窗口行内须含全部参数名与成功状态码、多方法路由每种方法至少出现一次），或让处理器参数表成为生产消费数据。

### t0135_test_f0002 - Token 轮换测试绕过生产管理器重建链路，仅证明可变 provider 重读

- 严重度：important
- 锚点：AC-0010「Token 重置后旧 Token 请求级失效」
- 位置：`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:262-271`
- 问题：该测试在同一服务端实例上变更捕获变量 `currentToken` 后断言旧 Token 401、新 Token 200，HTTP 请求级成立；但生产轮换机制不是同一实例换 provider：`OpenApiHttpServer` 的 provider 为构造时捕获值（`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:411-413`），轮换靠 `OpenApiServerManager.apply` 发现 Token 变化后停旧服务并新建（`open_api_http.kt:405-419`），设置页重新生成后经 `OpenApiServiceHost.sync`（`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:211-217`）触发。现行测试不经过管理器重建路径：若 `apply` 忽略 Token 变化直接返回已运行实例，本测试仍全绿，AC 声称的重置后失效在真实链路上可失效而测试无感。
- 建议：增补经 `OpenApiServerManager.apply(true, port, tokenA, ...)` 启动后以 TokenA 请求 200、`apply` 换 TokenB 后 TokenA 请求 401 且 TokenB 请求 200 的请求级测试（复用既有管理器测试基建），保留现测试作为服务端 provider 重读证据。

### t0135_test_f0003 - 在途原子急停测试未在停后、释放前探测门闩，断言无法区分门闩释放

- 严重度：minor
- 锚点：AC-0009 后半「原子在途急停分支有测试」
- 位置：`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:822-847`
- 问题：测试名声称 global stop 在原子在途时释放门闩，但断言序列为停接口 200、`stops==1`、测试自行放行 latch、在途请求 200、后续动作 200；后续动作在 latch 放行后执行，即使移除控制器 `gate.forceRelease()`（`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:298`），原子处理 `finally` 的正常 `gate.release(owner)`（`:344-346`）也会使后续动作 200，序列不变。核心可观察行为（原子在途时急停接口可用、不死锁、停后可再执行）已被断言，故仅为名称层过度声称与分支区分缺失。
- 建议：在 `release.countDown()` 前插入一次探测动作并断言其门闩/执行入口状态（依假运行时语义计数），或将测试名与断言收窄为「在途不死锁且停后恢复」。

### t0135_test_f0004 - 宿主侧四处类型化错误构造无测试，AC-0004 仅验证控制器映射层

- 严重度：minor
- 锚点：AC-0004「403/409 状态由类型化错误码产生」
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:535`、`:558`、`:569`、`:585`；映射测试在 `src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:290-313`
- 问题：HTTP 层测试以假运行时注入 `BUSY`/`RISK_BLOCKED` 结果，在两个方向上证明状态码与 reason 文案无关（无旧前缀仍 409、带旧 409 前缀仍 403），控制器映射可信；但宿主四处新构造 `ActionErrorCode.BUSY/RISK_BLOCKED` 的生产代码无任何测试断言其 `error.code`，任一处漏填 `error` 时真实 HTTP 链路回 400 而现行测试仍全绿。
- 建议：对宿主忙碌与风险拦截分支补返回值级断言 `error.code`（可达性受限分支可在结论中说明替代验证层级）。

### t0135_test_f0005 - secure_frame 缺 include_screenshot=true 且 SecureBlocked 组合断言

- 严重度：minor
- 锚点：AC-0001「不再由中文错误文案反推（服务测试断言两组合）」
- 位置：`src/app/src/test/java/com/aiou/agent/service/OnDemandCaptureTest.kt` 新增 `secure frame state comes from the capture provider for both screenshot modes`
- 问题：已断言组合为 include=false 且先前捕获受保护时 `secure_frame=true`（此组合能区分旧文案反推实现）、include=true 且捕获成功时 `false`；生产在 include=true 命中 SecureBlocked 时置真的新分支（`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:634-637`）无断言，该分支被删时现有两组合不变。
- 建议：补 include=true 时 hook 返回 SecureBlocked 后断言 `secure_frame=true` 的组合。

### t0135_test_f0006 - 真机证据 README 对 observation 的图注与文件内容矛盾

- 严重度：minor
- 锚点：AC-0011 最小证据链可复核性
- 位置：`docs/tasks/t0135_open_api_http_hardening_and_audit/evidence/README.md:10` 与同目录 `observation.json`
- 问题：README 称 observation「当前为测试 App 首页」，但 observation.json 的 `foreground_package` 为 `com.aiou.agent`、元素为设置页（顶栏设置、开放 API 与风险拦截等）。截图 `testapp_home.jpg` 才对应任务完成后测试 App 首页，README 将两者混述，影响证据链逐项复核的准确性；链路其余交叉一致（任务 id、运行日志 id、目标、21:22 时钟、删除端点 404 后计数不变）不受影响。
- 建议：修正该句图注为设置页观测（任务前），测试 App 首页以截图为准。

## 结论

- 改测方向复核：掩码回执改测（`risk_guard_toggle_test` 由 `assertTrue(verified)` 改为三态断言）由 AC-0002 规格变更驱动且断言更强（verified=false、maskedUnverified、countsAsCommitted、摘要不含「回读一致」、旧值残留仍提交但不谎报、空掩码不提交），不属迁就实现；其余断言删除仅 Token 测试更名（正文保留）与 Skill 契约重写，后者按 AC-0010 要求派生但参数/状态码绑定弱化，已报 t0135_test_f0001。危险模式扫描：新增测试无 `.skip`/`.only`、恒真断言、注释掉断言、静默错误指令命中；删除的 expect 仅上述两处且均有归因与替代断言。
- 本轮新发现：6 条（important 2、minor 4）
- 未进表的提示：405 探针已核实为真派生（迭代 `ROUTE_SPECS` 且生产门禁消费同一表）；accept 重置脚本测试已核实能区分旧 bug（fail/timeout 交错脚本下旧实现第三次 fail 累计达阈值 3 停监听，新实现每次心跳归零仍监听）；429 测试经真实 socket 与生产限流器注入、轮询审计文件断言 `status=429`，为请求级证据，此三项不另报 finding。疑似系统性缺口经只读任务清单核对无等价项。
- 总体判断：FAIL。两条 important 未解决且 AC-0010 复验为 TICK-VOID；其余 AC 均有可信测试支撑，定向与全量 JVM 单测由 reviewer 独立重跑全绿（定向 58 项、全量 app 486 项 + testapp 19 项，零失败零跳过）。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。OnDemandCaptureTest 双组合断言（不请求截图时受保护如实 true、请求截图成功时 false）经独立重跑通过，且 include=false 组合能区分旧文案反推。
- AC-0002：TICK-VALID，re_verified。三态回执（明文 verified 既有套件、掩码 maskedUnverified、新旧值残留与空掩码不一致分态）断言齐全且由规格变更驱动改测。
- AC-0003：TICK-VALID，re_verified。`callBannerHint` 开关双态提示词断言（开启严禁点击、关闭不含严禁且明示风险拦截已关闭）经重跑通过。
- AC-0004：TICK-VALID，re_verified。HTTP 层双向文案误导测试证明 409/403 由类型化错误码决定；宿主构造层缺口见 t0135_test_f0004（minor）。
- AC-0005：TICK-VALID，re_verified。死代码/死参数引用 grep 无残留（HTTP 清日志接口、base64、isAtomicRunning、type 的 target 解析均已删），全量 JVM 单测独立重跑 486+19 全绿。
- AC-0006：TICK-VALID，re_verified。真实 socket 路由测试断言删除端点 404 且留存日志仍可读，Skill 契约负断言同步覆盖。
- AC-0007：TICK-VALID，re_verified。威胁模型决策文档已入库并载明 0.0.0.0 与残余风险；端点选取单元测试断言 rmnet/USB/蓝牙/回环过滤与无 Wi-Fi 回退。
- AC-0008：TICK-VALID，re_verified。UI 测试以真实点击断言开启/关闭确认两分支的保存失败提示文案、开关回滚与持久化值不变。
- AC-0009：TICK-VALID，re_verified。脚本化 socket 交错序列能区分计数归零语义，在途急停核心行为（停接口可用、计数与停后恢复）已断言；门闩释放区分缺失见 t0135_test_f0003（minor）。
- AC-0010：TICK-VOID，re_verified。429、端点实际地址与双开关独立性为请求/UI 级证据，但 Skill 参数/状态码断言未与路由绑定（t0135_test_f0001）、Token 轮换绕过管理器重建链路（t0135_test_f0002），派生与轮换两项声称不成立。
- AC-0011：TICK-VALID，trust_prior。依赖真机采集归档：health 双态、observation、任务 202 至 finished、日志列表/详情、删除端点 404 对照与前台截图齐全且跨文件交叉一致（图注误述见 t0135_test_f0006，minor）；真机来源本身无法由 reviewer 独立重采。

coverage = 10 / 11

verdict: FAIL

## Round 2 (2026-12-09T21:37:32+08:00)

reviewed_scope: c8736e0e4e6a5a3d

### 前轮 finding 复核

- t0135_test_f0001：已消除。以当前 Skill 文档复跑 Round 1 三个变异的等价逻辑（逐方法模板行检查 + 首次出现后 1500 字符窗口）：删固件行 202 记载 → 仅该路由 success 202 窗口断言红；删 GET /v1/history 行 → 仅该路由 GET 方法断言红；删 swipe 示例的 `duration_ms` → 仅该路由参数断言红。现行文档全量断言通过。残余窗口松动另报 t0135_test_f0007（minor）。
- t0135_test_f0002：已消除。新增经生产 `OpenApiServerManager.apply` 轮换的请求级测试（`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:342-358`）：旧 Token 200 → `apply` 换新 Token → 旧 Token 401、新 Token 200；管理器忽略 Token 变化时该测试必红。
- t0135_test_f0003：已消除。急停后、latch 放行前插入探针任务（`open_api_server_test.kt:859-863`）：门闩已释放时探针创建得 202，删 `forceRelease` 则仍被在途原子占用而得 409，序列可区分。
- t0135_test_f0004：已消除（主体三分支）。新增宿主级测试（`src/app/src/test/java/com/aiou/agent/service/OnDemandCaptureTest.kt:276-338`）经真实 `executeAtomicAction` 与服务窗口钩子断言 BUSY、密码框 RISK_BLOCKED、自身界面 RISK_BLOCKED 三处 `error.code`；DEV_TEST 分支残余见 t0135_test_f0008（minor）。
- t0135_test_f0005：已消除。新增 include_screenshot=true 且 SecureBlocked 组合断言（`OnDemandCaptureTest.kt:232-239`），并补前台切换后陈旧标志清除断言（`:241-265`）。
- t0135_test_f0006：已消除。证据 README 图注已改与 `observation.json` 一致（设置页、`com.aiou.agent`，见 `evidence/README.md:10`）。

### 本轮新发现

### t0135_test_f0007 - Skill 窗口绑定对通用参数名仍松动，测试注释声称强于实现

- 严重度：minor
- 锚点：AC-0010「Skill 契约测试从服务端路由派生方法/参数/状态码」
- 位置：`src/app/src/test/java/com/aiou/agent/api/open_api_skill_contract_test.kt:35-39`（注释 `:18-20`）
- 问题：1500 字符窗口在密集章节内仍可被邻位路由满足：复跑变异常见删 tap 自身 `{"x":500,"y":900}` 示例后断言仍全绿（邻位 long_press 示例在窗口内含 x/y）；参数以子串匹配，`"token"` 可被 `api_token_configured` 等无关词满足。Round 1 三个具体变异已变红，故为残余松动而非原 finding 未修；但注释「不被其他路由的同名字段满足」声称过强。
- 建议：窗口收窄至路由章节边界，或对通用短参数名要求带引号/字段形态匹配，并修正注释声称。

### t0135_test_f0008 - 宿主 DEV_TEST 围栏分支的类型化错误码无断言

- 严重度：minor
- 锚点：AC-0004「403/409 状态由类型化错误码产生」
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:576-592`；宿主测试 `src/app/src/test/java/com/aiou/agent/service/OnDemandCaptureTest.kt:276-338`
- 问题：新增宿主测试覆盖 BUSY、风险原因、自身界面三处 `ActionErrorCode` 构造；DEV_TEST 模式围栏分支（风险拦截关闭且 scopeMode=DEV_TEST 时）的 `RISK_BLOCKED` 构造无断言，该分支 scopeMode 经密钥存储配置加载，在 Robolectric 中无现成注入接缝。余三处同型构造已断言，风险仅限该分支漏填 `error` 时回 400 无测试感知。
- 建议：为 `executeAtomicAction` 的 scopeMode 增加可注入接缝后补 DEV_TEST 分支断言，或在测试注释中明示该分支以同型构造人工核对替代。

## 结论

- 改测方向复核：Round 2 改测均为强化方向（逐方法全量、窗口绑定、管理器真实轮换、停中探针、宿主三分支、截图受保护组合），无迁就实现的新弱化；危险模式复扫无 skip/only、恒真断言、注释断言、静默错误命中。
- 本轮新发现：2 条（均为 minor）
- 未进表的提示：无。定向测试首跑曾出现结果 XML 写入失败（0 字节文件）致构建中断，单类重跑与全量重跑均全绿，属执行环境瞬时故障而非断言失败，已在最终回复披露。
- 总体判断：PASS。前轮 2 条 important 与 4 条 minor 均已消除，AC-0010 复验改判有效；仅剩 2 条新 minor 不阻断。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。截图双组合加受保护组合与前台切换陈旧清除均有断言，全量重跑通过。
- AC-0002：TICK-VALID，re_verified。三态回执断言不变且更强，定向重跑通过。
- AC-0003：TICK-VALID，re_verified。横幅提示词双态断言不变，定向重跑通过。
- AC-0004：TICK-VALID，re_verified。控制器双向文案无关映射加宿主三分支 `error.code` 断言，DEV_TEST 残余见 t0135_test_f0008（minor）。
- AC-0005：TICK-VALID，re_verified。死代码无残留，全量 JVM 单测独立重跑 app 488 项 + testapp 19 项，零失败零跳过。
- AC-0006：TICK-VALID，re_verified。删除端点 404 与日志留存 intact 断言不变，定向重跑通过。
- AC-0007：TICK-VALID，re_verified。威胁模型决策已入库，地址过滤新增 ccmni/wwan 蜂窝接口断言，定向重跑通过。
- AC-0008：TICK-VALID，re_verified。风险开关保存失败双分支 UI 断言不变（首跑 XML 写入瞬时故障后单类重跑 8 项全绿）。
- AC-0009：TICK-VALID，re_verified。accept 脚本序列区分计数归零，在途急停新增停中探针后能区分门闩释放。
- AC-0010：TICK-VALID，re_verified。管理器轮换请求级失效、429 与审计行、端点与双开关独立性、逐方法与窗口绑定参数/状态码均有断言且 Round 1 三变异现已变红；残余松动见 t0135_test_f0007（minor）。
- AC-0011：TICK-VALID，trust_prior。依赖真机采集归档交叉复核：图注已修正与文件一致，任务与日志链、删除端点对照、截图齐全；真机来源本身无法独立重采。

coverage = 10 / 11

verdict: PASS

## Round 3 (2026-12-09T21:44:09+08:00)

reviewed_scope: 4998500b1efa851a

### 前轮 finding 复核

- t0135_test_f0007：已消除。Skill 契约改为独立词形边界匹配 + 最佳相邻片段（`src/app/src/test/java/com/aiou/agent/api/open_api_skill_contract_test.kt:27-71`）：片段止于下一个不同模板首次出现、取参数边界覆盖最全的出现片段且全部参数须同处该片段，`api_token_configured` 不再满足 `token`、`x1` 不再满足 `x`。以等价逻辑复跑变异：删 tap 标题示例 x/y（及连带删 curl 示例）→ tap 的 x/y 双双变红；全文档 `"token"` 键改名（`api_token_configured` 保留）→ connect 与 firmware-upgrade 的 token 双双变红；删固件 202 → 变红；删 GET /v1/history 行 → 变红；附带删 swipe/long_press 的 `duration_ms` → 均变红。测试注释（`:18-21`）现准确描述边界匹配、片段定义与取最全者机制，残余理论松动（末尾出现片段延伸至文末）属该已声明机制内且当前变异不能借以过关，属诚实文档而非新 finding。
- t0135_test_f0008：同意遗留处置。处置表记为 minor/遗留并指向 t0142，t0142 草稿存在（状态 draft，note 与正文背景指明 DEV_TEST 分支 `RISK_BLOCKED` 缺口、影响与 seam 需求），形式有效，故该 minor 以遗留关闭，不要求在本 task 内修复。
- t0135_test_f0001~f0006：Round 2 已判消除，本轮无回退（Skill 契约重写未触动其余断言，定向与全量重跑全绿，见结论）。

### 本轮新发现

本轮新发现：0 条，无新 finding。

## 结论

- 改测方向复核：本轮 Skill 改测为加强绑定（子串→独立词形、固定 1500 窗口→相邻片段最全者），无迁就实现；其余测试文件本轮无新增弱化，危险模式复扫无命中。
- 本轮新发现：0 条
- 未进表的提示：无
- 总体判断：PASS。f0007 真修复、f0008 有效遗留至 t0142，无 critical/important/minor 未处置项，AC 复验全部 TICK-VALID。
- 系统性 follow-up：t0142（DEV_TEST 分支类型化错误断言，草稿已立）

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。捕获提供方双组合、受保护组合与切换清除断言不变，定向重跑通过。
- AC-0002：TICK-VALID，re_verified。三态掩码回执断言不变，定向重跑通过。
- AC-0003：TICK-VALID，re_verified。横幅提示词双态断言不变，定向重跑通过。
- AC-0004：TICK-VALID，re_verified。映射层双向文案无关加宿主三分支错误码断言；DEV_TEST 分支缺口已有效遗留 t0142。
- AC-0005：TICK-VALID，re_verified。全量 JVM 单测独立重跑 app 488 项 + testapp 19 项，零失败零跳过。
- AC-0006：TICK-VALID，re_verified。删除端点 404 与日志留存断言不变，定向重跑通过。
- AC-0007：TICK-VALID，re_verified。威胁模型决策与地址过滤断言不变，定向重跑通过。
- AC-0008：TICK-VALID，re_verified。风险开关保存失败双分支 UI 断言不变，定向重跑通过。
- AC-0009：TICK-VALID，re_verified。accept 计数归零脚本与停中探针断言不变，定向重跑通过。
- AC-0010：TICK-VALID，re_verified。参数改独立词形边界匹配加最佳相邻片段绑定，tap x/y、token 子串、固件 202、GET history、duration_ms 五组变异复跑均变红；其余子项断言不变。
- AC-0011：TICK-VALID，trust_prior。依赖真机采集归档交叉复核，文件内容本轮未变，图注已与文件一致。

coverage = 10 / 11

verdict: PASS
