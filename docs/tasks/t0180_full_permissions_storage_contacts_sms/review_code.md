# Task review t0180（reviewer_focus: 代码）

- task：`t0180_full_permissions_storage_contacts_sms`
- spec：`docs/tasks/t0180_full_permissions_storage_contacts_sms/task.md`
- diff_anchor：`86982e73fad2707fc1ce488d278dbeb30b62dc93`
- target：`git diff 86982e73fad2707fc1ce488d278dbeb30b62dc93`
- round：1
- reviewed_at：2026-12-12T05:47:30+08:00

reviewed_scope: 577e860f2b94868e

## Findings

### t0180_code_f0001 - 下载缺权分类依赖行可见性与首命中集合，无权下载仍可回 404 且缺权权限标识可错指

- 严重度：important
- 锚点：AC-0002、AC-0005
- 位置：`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:1990-2062`（`downloadMedia`）
- 问题：`Missing` 仅在两种情形产生：查到行且 `canRead` 为假（2032-2035）、或某集合 query 抛 `SecurityException`（2025-2028）。Android scoped storage 下无权限 query 只返回自有行，他方条目行不可见且不抛异常：零媒体权限（或仅图片权限时下载他方视频、部分照片授权时下载未选照片）请求既存条目，三集合均空游标，`missingCandidate` 为 null，落 2060 行 `NotFound`，控制层回 404「媒体不存在」——正是 AC-0005 要消除的缺权伪装 404。反向情形同样错分类：provider 对无权集合 query 抛 `SecurityException` 时，`missingCandidate` 只取首个命中集合（2026 行 `if (missingCandidate == null)`），下载他方音频在图片集合先抛异常即被记为 `media_images`，全集合无行时回错误的缺权权限标识；真不存在的 `media_id` 在部分未授权状态下也可能因同一首命中回 403 而非 404。控制层密封映射（Found/Missing/NotFound）本身完备，缺陷在宿主结果分类不可靠区分「不存在」与「无权」。
- 建议：下载入口补与 `listMedia` 一致的权限预检语义：未找到可见行且无任何媒体权限（或行所在类型权限缺失）时回 `Missing` 而非 `NotFound`；`SecurityException` 按集合分别记候选、不得以首命中代表未知类型条目；仅当相关权限齐备且全集合空游标才回 `NotFound`。补宿主层下载授权矩阵测试（零权限他方条目、部分权限异类型条目、已授权真不存在）。

### t0180_code_f0002 - 列表单次 try 包裹三集合，任一集合 SecurityException 清空已授权条目并误标 app_written_only

- 严重度：important
- 锚点：AC-0005、AC-0002
- 位置：`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:1911-1941`（`listMedia`）
- 问题：1925-1928 单个 try 依次查图片/视频/音频三集合；任一集合 query 抛 `SecurityException`（无对应媒体权限的集合在部分授予时最易触发）即进 catch，`rows.clear()` 丢弃已查到的已授权集合条目，改走 owner-only 回退并把 `effectiveScope` 覆盖为 `app_written_only`（1930 行）。如仅授予 `READ_MEDIA_IMAGES`：图片已查到真实条目后视频集合抛异常，最终只剩自有项且 scope 不是据实的 `partial_visible`，违 AC-0005「部分授权只返回可选范围内条目、scope 据实标明」。回退查询再被 `runCatching`（1932 行）吞错：回退也失败时以 Ready 空 items 返回，空列表伪装失败。scope 预检已通过（至少一项媒体权限授予）却输出 `app_written_only`，标签与实际授予态矛盾；与零权限时列表硬回 Missing、自有项下载按 `canRead` 自有恒可读（`permission_framework.kt:92`）三处 owner 语义互不一致。
- 建议：按集合独立 try：单集合 `SecurityException` 只排除该集合并从最终 scope 扣除对应类型，已成功集合条目保留；owner 回退仅作用于失败集合且失败不得静默吞为 Ready 空列表。补部分授予下列表的宿主层测试（仅图片授权时含图片真实条目且 scope=partial_visible）。

### t0180_code_f0003 - media_partial 注册忽略 SDK 门槛且单独请求 VISUAL 权限不符合平台部分授权流程

- 严重度：minor
- 锚点：AC-0001、AC-0003
- 位置：`src/app/src/main/java/com/obot/app/api/permission_framework.kt:133-141`；`src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:287-288`
- 问题：`MediaPermissions.partialGranted` 已以 `sdkInt >= 34` 为门槛（64-65 行），但 `PermissionRegistry.specs` 无条件注册 `media_partial`：Android 13 及以下状态视图恒展示一条不可授予的权限（`granted=false`），对其调用拉起接口时只请求 `READ_MEDIA_VISUAL_USER_SELECTED`（287-288 行透传 `spec.permissions`），该系统版本无部分授权概念，请求即被拒并可能触发永久拒绝转应用详情页。Android 14+ 平台做法是重选时把 VISUAL 与 `READ_MEDIA_IMAGES`/`READ_MEDIA_VIDEO` 在单次操作中一并请求，单独请求 VISUAL 不在官方流程内；全量授予时 VISUAL 本身也为未授予，状态视图对 `media_partial` 单独标 false 易误导调用方继续拉起。
- 建议：`specs(sdkInt < 34)` 不注册 `media_partial`；`media_partial` 的拉起权限改为与图片媒体权限配对请求（如 `READ_MEDIA_IMAGES + READ_MEDIA_VISUAL_USER_SELECTED` 的重选语义），或将其降为仅状态展示、不可独立拉起的条目并在 hint 明示。

### t0180_code_f0004 - OpenApiRuntime 默认实现保留静默空列表，密封类型防线可被忘 override 绕过

- 严重度：minor
- 锚点：AC-0002（行为缺陷：未覆写即静默降级）
- 位置：`src/app/src/main/java/com/obot/app/api/open_api_runtime.kt:167-185`
- 问题：新增密封结果后，默认 `listMedia` 仍回 `Ready(scope=unavailable, items=[])`、`permissionStatusJson` 回空 `permissions` 的 ok 响应、`downloadMedia` 回 `NotFound`。生产 Standalone 运行时已覆写三者，但任何新 runtime（含后续批次接入）忘记覆写时编译不受拦、直接以 200 空列表/空状态伪装，与本批「禁止静默降级、缺权不以空列表伪装」的框架不变量相悖；现有测试替身依赖默认值，等于把不安全默认固化进测试。
- 建议：默认 `listMedia` 改回 `Missing` 或直接移除默认实现迫使每个 runtime 显式覆写；测试替身逐个显式声明媒体结果。后续批次注册新能力时沿用此约束。

## 结论

- 本轮新发现：4 条（important 2、minor 2）
- 未进表的提示：
    - 静默拉起核查：媒体缺权路径只回 403 结构，不自动调用拉起；`requestOptionalPermission` 全仓仅控制层 `POST /v1/permissions/request` 一处显式调用，`PermissionRequestActivity` 为 `exported=false` 且仅经内部 `request()` 启动，手机端无内部静默触发。接口语义边界：端点无 consent 字段，是否已向用户说明并征得同意属调用方协议义务，接口层不可验证（既有零鉴权 LAN 模型下另有系统授权面须用户当面操作）；按现行契约可测试性声明（只断言拉起类型与目标标识）不出 finding，列此观察供真机走查留意拉起频率。
    - owner-only 范围外观察：`deleteMedia`/`mediaRow`（`standalone_agent_host.kt:1959-1988`、`2064-2068`）未随音频入列更新，仍只查图片/视频两集合且首集合抛 `SecurityException` 即返回 null，音频条目走既有 DELETE 必 404 且裸 `media_id` 跨集合碰撞为既有歧义；本批 AC 只锁列表/下载，列观察不进 finding，建议后续批次一并收口。
    - 文件过大（按降级规则仅提示）：`standalone_agent_host.kt` 3248 行、`open_api_controller.kt` 1652 行、`standalone_open_api_runtime.kt` 811 行、`api_full_surface_test.kt` 1649 行，均超阈值且本 task 净增行数；新建 `permission_framework.kt` 164 行、`permission_request_activity.kt` 76 行未超阈值。
    - 圈复杂度：`downloadMedia` 手算约 10，建议拆查询与开流两段；未达 15 阈值不进 finding 表。
    - 已扫未命中：安全面（新端点权限标识经注册表白名单校验、承载页不导出、无凭证落盘）；契约面（控制层 sealed 穷举、路由表双端点登记）；极简面（`minimal_unsupported_routes.kt` 仅剩三段，voice 两端点不再回 501 且其余三族错误码不变）。
- 总体判断：FAIL。框架、清单声明与极简解封落地属实，但宿主层下载与列表的两处缺权分类缺陷使 AC-0002/AC-0005 在真实 provider 行为下不成立。
- 系统性 follow-up：无
- reviewer 实测：定向重跑 `PermissionFrameworkTest`、`PermissionRequestActivityTest`、`ApiFullSurfaceTest` 三类全绿；`tests/unit/test_verify_apk_flavors.py` 6 passed；debug/release 合并清单均含五项媒体权限且 `READ_EXTERNAL_STORAGE` 带 `maxSdkVersion=32`。未跑全量套件（已知单 worker 堆溢出，分片复验）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。状态视图经真实 checker 生成四项条目且未知标识 POST 回 400 UNKNOWN_PERMISSION，相关 JVM 类重跑全绿（media_partial 的 SDK 门槛瑕疵见 f0003，不推翻本条主体）。
- AC-0002：TICK-VOID，re_verified。统一缺权结构在控制层与列表入口成立，但宿主下载在行不可见时回 404、SE 首命中错指权限（f0001），未授权下载不保证回统一结构。
- AC-0003：TICK-VALID，re_verified。运行时经透明承载页拉起弹窗、永久拒绝转应用详情、已授权直回 granted=true、特殊/应用设置分流代码就位；Robolectric 承载页用例与控制层拉起用例重跑全绿（页面呈现为已批准不测项）。
- AC-0004：TICK-VALID，re_verified。源清单五项声明与 debug/release 合并清单一致，APK 门禁脚本媒体校验单测 6 passed。
- AC-0005：TICK-VOID，re_verified。列表零权限回 Missing 成立，但部分授予时单 try 回退误标 scope 并丢已授权条目（f0002）、无权下载可回 404（f0001），授权矩阵在宿主层不真实闭环。
- AC-0006：TICK-VALID，re_verified。极简集合移除 voice 段，定向重跑 ApiFullSurfaceTest 极简用例确认 voice 两端点回 200、tasks/vlm-profiles/wake-words 仍回 501 UNSUPPORTED_IN_MINIMAL_MODE。
- AC-0007：TICK-VALID，re_verified。媒体既有字段与列表结构序列化未改（仅外包 Found），ApiFullSurfaceTest 整类重跑全绿且新增缺权路径在控制层有回归断言（宿主层缺口见 f0001/f0002，归 AC-0002/AC-0005）。

coverage = 7 / 7

verdict: FAIL

## Round 2 (2026-12-12T05:57:38+08:00)

reviewed_scope: dde7365e8f85d179

## 结论

- 前轮 finding 复核：
    - t0180_code_f0001：主体已消除，残余另立 f0005。逐集合完全可见性分类已落地：不可见集合（无对应权限且空游标或 SE）记入候选、全部集合可见且空才 NotFound（`standalone_agent_host.kt:2002-2050`、`2077-2082`），无权下载不再伪装 404；但无行时仍取首个候选为权限标识，见 f0005。
    - t0180_code_f0002：主体已消除，残余另立 f0006。已改为逐集合 try，单集合 SE 只回退该集合为自有项、不再清空其余集合，回退失败向上抛出不再吞错（`standalone_agent_host.kt:1925-1940`）；`all_visible` 预检下单集合降级时的 scope 标签残余见 f0006。
    - t0180_code_f0003：已消除。`media_partial` 仅 SDK≥34 注册（`permission_framework.kt:135-150`），拉起经 `launchPermissions` 与图片权限配对（`permission_framework.kt:156-161`、`standalone_open_api_runtime.kt:288-291`）。
    - t0180_code_f0004：已消除。`listMedia`/`downloadMedia`/`permissionStatusJson`/`requestOptionalPermission` 已去默认实现（`open_api_runtime.kt:167-180`）；生产运行时与全部测试替身均已显式覆写，定向测试编译并运行全绿。
- 本轮新发现：2 条（均为 minor）
- 未进表的提示：
    - 下载 granted 但 provider 抛 SE 的竞态边缘：checker 判定已授予而 query 抛 SE 时该集合不入候选，全集合空可落 NotFound；与 f0005 同源，建议一并在分类契约中明示。
    - `mediaRow` 已补音频集合（`standalone_agent_host.kt:1969`），但首集合 SE 即返回 null 的既有行为未变，DELETE 自有视频在图片集合 SE 时仍回 404；裸 `media_id` 跨集合碰撞歧义仍在，均属既有路径观察。
    - 静默拉起复核不变：无内部自动拉起路径，配对拉起仅由显式 POST 触发。
    - 文件过大（按降级规则仅提示）：`standalone_agent_host.kt` 3269 行、`open_api_controller.kt` 1652 行、`standalone_open_api_runtime.kt` 814 行、`api_full_surface_test.kt` 1649 行仍超阈值（均为既有大文件，本轮净增集中在宿主媒体段与新建测试）。
    - 圈复杂度：`downloadMedia` 手算约 11，达结论提示阈值，建议拆查询分类与开流两段，不进 finding 表。
- 总体判断：PASS。前轮两条 important 主体已真修，无新增 critical/important，仅剩 f0005/f0006 两条 minor 残余。
- 系统性 follow-up：无
- reviewer 实测（本轮）：定向重跑 `StandaloneAgentHostMediaTest`、`StandaloneAgentHostMediaPartialTest`、`PermissionFrameworkTest`、`StandaloneRuntimePermissionTest`、`PermissionRequestActivityTest`、`ApiFullSurfaceTest`、`OpenApiServerTest`、`ApiStandaloneRoutingTest` 全绿；`tests/unit/test_verify_apk_flavors.py` 7 passed。未跑全量单测（已知单 worker 堆溢出，分片运行）。

### t0180_code_f0005 - 不可见下载的缺权权限标识恒取首个不可见集合，与条目真实类型可不一致

- 严重度：minor
- 锚点：AC-0002
- 位置：`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:2077-2079`
- 问题：无行时返回 `invisibleCandidates.firstOrNull()`，即固定顺序图片→视频→音频下第一个不可见集合。零权限下载他方音频（id 在图片/视频集合均无行、音频行不可见）时候选为三者，首个恒为 `media_images`，hint 指向图片权限，与条目所需 `media_audio` 不符；调用方按标识逐项授权需多轮绕行到真实类型才可用。行可见时经 `permissionIdForMime` 的路径不受影响（2053-2056 行），故仅剩不可见条目一类。404 伪装已消除、能力不执行不受影响，故 minor。
- 建议：明确裸 `media_id` 不可见时的标识契约（二选一并写入接口文档）：将标识定义为「当前第一项缺失的媒体权限」并在 hint 明示顺序语义，或尽量以类型可探查的方式（单集合 Files 查询等）定型后再回标识；补零权限下载音频期望标识的宿主用例锁定所选语义。

### t0180_code_f0006 - 全授予下单集合降级时 scope 误标 app_written_only

- 严重度：minor
- 锚点：AC-0005
- 位置：`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:1939-1940`
- 问题：`effectiveScope` 在任一集合降级且预检 scope 为 `all_visible` 时无条件标 `app_written_only`，但其余未降级集合仍返回全量条目（含他方项），实际可见范围不是仅自有项，1939 行注释「实际可见范围降级为仅自有项」与行为不符。全集合均降级时标签才准确。标签为保守低标、不伪装数据，故 minor。
- 建议：按降级集合数计：仅部分集合降级时标 `partial_visible`，全集合降级才标 `app_written_only`；补全授予下单集合 SE 的列表用例锁定标签。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。状态视图按 SDK 注册（三项媒体权限恒注册、media_partial 仅 SDK≥34），未知标识回 400，PermissionFrameworkTest 与 StandaloneRuntimePermissionTest 本轮重跑全绿。
- AC-0002：TICK-VALID，re_verified。不可见集合全部入候选、无行时必回统一 Missing 结构而不以 404/空列表伪装（f0005 的首候选标识残余为 minor，不推翻本条）。
- AC-0003：TICK-VALID，re_verified。运行时拉起经 launchPermissions 配对（media_partial 与图片权限同请求）、永久拒绝转应用详情、已授权直回，StandaloneRuntimePermissionTest 与 PermissionRequestActivityTest 本轮重跑全绿。
- AC-0004：TICK-VALID，re_verified。清单五项媒体权限与 READ_EXTERNAL_STORAGE maxSdkVersion=32 未变，APK 门禁脚本单测本轮 7 passed。
- AC-0005：TICK-VALID，re_verified。StandaloneAgentHostMediaTest 以假 MediaStore 系统提供者驱动生产 listMedia/downloadMedia：零权限 Missing、仅图片部分可见含自有异类、视频集合 SE 不牵连图片、跨类型下载 Missing、全授予真不存在 NotFound 均锁定（f0006 标签残余为 minor）。
- AC-0006：TICK-VALID，re_verified。极简集合未回退，ApiFullSurfaceTest 极简用例本轮重跑确认 voice 两端点 200、三端点族仍 501 且错误码不变。
- AC-0007：TICK-VALID，re_verified。既有媒体字段与列表结构序列化未改，宿主与控制层媒体/缺权用例本轮定向重跑全绿。

coverage = 7 / 7

verdict: PASS

## Round 3 (2026-12-12T06:01:05+08:00)

reviewed_scope: fa342676984ce670

## Findings

无（本轮 0 条新发现）。

## 结论

- 前轮 finding 复核：
    - t0180_code_f0005：已消除（契约化处置）。无可见行时权限标识仍取第一候选，但该语义已明确契约化：`docs/guides/open_api.md:84` 与两份 Skill 镜像均写明「第一项缺失媒体权限（图片→视频→音频优先级），逐项授权后重查仍无行且各项齐备才回 404」；宿主测试以零权限下载他方音频期望 `media_images`（`standalone_agent_host_media_test.kt:174-178`）与部分授权未选照片期望 `media_images`（299-303 行）双锁定。以 diff 为准，标识不再构成未文档化的误指。
    - t0180_code_f0006：已消除。scope 改按降级集合数标定：全集合降级才 `app_written_only`，部分降级且预检全授予时 `partial_visible`（`standalone_agent_host.kt:1919`、`1939-1944`）；新增全授予下单集合失败用例断言 `partial_visible` 且保留其余集合条目（`standalone_agent_host_media_test.kt` full grants with single collection failure）。
    - Round 1 的 f0001-f0004 与 Round 2 结论无回退：本轮未触及下载分类、注册表、接口默认面与极简路由。
- 本轮新发现：0 条
- 未进表的提示：
    - 指纹后交付面变化已核：生产侧仅宿主 scope 标定与 `PermissionRequestActivity` 永久拒绝判定抽为纯函数 `shouldOpenSettingsAfterDenial`（`permission_request_activity.kt:48`、`64-67`，语义与原内联条件一致）；其余为文档契约句、测试用例与 progress，无其他生产面变化，未见新问题。
    - 既有观察不变：`mediaRow` 首集合 SE 即返回 null、裸 `media_id` 跨集合碰撞、授予竞态下 granted 但 SE 的边缘分类，均属既有路径/已提示残余，不重开 finding。
    - 文件过大仅提示不变：`standalone_agent_host.kt` 3273 行；`downloadMedia` 圈复杂度约 11 仍达结论提示阈值。
- 总体判断：PASS。Round 2 两条 minor 已真修，无新增 critical/important，AC 全条 VALID。
- 系统性 follow-up：无
- reviewer 实测（本轮）：定向重跑 `StandaloneAgentHostMediaTest`、`StandaloneAgentHostMediaPartialTest`、`PermissionRequestActivityTest`、`PermissionFrameworkTest`、`StandaloneRuntimePermissionTest`、`ApiFullSurfaceTest` 全绿；`tests/unit/test_verify_apk_flavors.py` 7 passed。未跑全量单测（已知单 worker 堆溢出约束不变）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。权限状态视图注册面未变（media_partial 仅 SDK≥34），PermissionFrameworkTest 本轮重跑全绿。
- AC-0002：TICK-VALID，re_verified。统一缺权结构成立；无可见行标识契约已在 guide 与双 Skill 明示第一项缺失优先级并由零权限音频用例锁定。
- AC-0003：TICK-VALID，re_verified。拉起分流与配对请求未变，承载页判定抽纯函数后语义等价，PermissionRequestActivityTest 与 StandaloneRuntimePermissionTest 本轮重跑全绿。
- AC-0004：TICK-VALID，re_verified。清单与合并清单未变，APK 门禁脚本单测本轮 7 passed。
- AC-0005：TICK-VALID，re_verified。宿主媒体矩阵本轮重跑全绿，新增全授予单集合降级标 partial_visible 用例与第一项缺失标识契约用例均锁定。
- AC-0006：TICK-VALID，re_verified。极简路由面未变，ApiFullSurfaceTest 极简用例本轮重跑全绿。
- AC-0007：TICK-VALID，re_verified。媒体既有字段与列表结构序列化未改，宿主与控制层相关类本轮定向重跑全绿。

coverage = 7 / 7

verdict: PASS
