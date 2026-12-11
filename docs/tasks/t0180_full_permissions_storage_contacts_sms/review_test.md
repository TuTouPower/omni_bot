# Task review t0180（reviewer_focus: 测试）

- task：`t0180_full_permissions_storage_contacts_sms`
- spec：`docs/tasks/t0180_full_permissions_storage_contacts_sms/task.md`
- diff_anchor：`86982e73fad2707fc1ce488d278dbeb30b62dc93`
- target：`git diff 86982e73fad2707fc1ce488d278dbeb30b62dc93`
- round：1
- reviewed_at：2026-12-12T05:46:31+08:00

reviewed_scope: 577e860f2b94868e

## Findings

### t0180_test_f0001 - 宿主 MediaStore 列表/下载授权矩阵无宿主级测试，纯函数加假替身掩盖接线缺口

- 严重度：important
- 锚点：AC-0005（有权含音频真实条目与据实 scope、部分授权只返可选范围、下载回读字节）；AC-0002 的宿主侧产出 Missing 同受影响
- 位置：`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:1911`、`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:1990`；替身在 `src/app/src/test/java/com/obot/app/api/api_full_surface_test.kt:144`；纯逻辑在 `src/app/src/test/java/com/obot/app/api/permission_framework_test.kt:20`
- 问题：新增覆盖只有两层：`PermissionFrameworkTest` 以 checker 注入验纯函数 `scope()`/`canRead()`，`ApiFullSurfaceTest` 以 `SurfaceRuntime` 假替身直接回 `Missing`/`Ready`/`NotFound` 验控制器映射。宿主 `listMedia`/`downloadMedia` 本身无任何用例执行（测试树内无宿主级调用）。后果可验证：把 `standalone_agent_host.kt:1915` 的无权回 `Missing` 改回静默 `Ready(app_written_only)`、删掉音频集合（`:1923`）、或让 `downloadMedia` 三集合轮询与 `canRead` 接线失效，全部新增测试仍绿，AC-0005 三条关键行为（有权真实数据、无权缺权、部分范围）看似覆盖实际未验。部分可见最尖锐：宿主列表对三集合无条件查询（`:1925` 起）且无逐项 `canRead` 过滤，单个集合抛 `SecurityException` 即在同一 catch 清空全部行回 `app_written_only`（`:1929`）；只授图片或 Android 14 部分照片授权时可观察结果是丢弃已授图片行只剩自有项，与纯函数测试断言的 `partial_visible` 不是同一行为，现有测试测不出。
- 建议：补宿主级 Robolectric 用例（注册假 ContentProvider 或等价可控 resolver）：无权列表/下载回 Missing、授权列表含该图/视频/音频条目且 scope 据实、部分授权只返可选范围、下载 Found 字节/Missing/真不存在 404 三态。若 Robolectric 无法仿真 provider 权限执行而需抽出宿主查询与过滤胶水另置测试层，亦须保证上述接线被用例真实执行，不得继续以纯函数加控制器假替身冒充授权矩阵。

### t0180_test_f0002 - 按需拉起真实分发与权限请求发起无断言

- 严重度：important
- 锚点：AC-0003（拉起分流、授予后重调可用、拒绝后不执行加中止语义的拉起侧半程）
- 位置：`src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:279`；`src/app/src/test/java/com/obot/app/ui/permission_request_activity_test.kt:26`；替身回值在 `src/app/src/test/java/com/obot/app/api/api_full_surface_test.kt:178`
- 问题：控制器用例以假替身直接回 `Launched`/`AlreadyGranted`（`api_full_surface_test.kt:178` 存限定）、只验响应映射，不执行真实分发：按 spec 查表、`checkSelfPermission` 已授予短路、按 `auth_type` 拉起承载 Activity 或设置页、失败回 `LaunchFailed`（`standalone_open_api_runtime.kt:279` 起），测试树无一处调用该真实方法，改坏分发现有用例仍绿。Activity 侧两条用例真实覆盖「已授即结束」与「永久拒绝人工回投后转应用详情设置并结束」，但未授予时 `onCreate` 确实发出 `requestPermissions` 无任何断言，回调的授予完成与非永久拒绝两个分支也无用例；删除请求发起或让非永久拒绝误转设置，现有用例仍绿（回调用人工直调 `onRequestPermissionsResult`，不走请求到回投全链）。
- 建议：给 `StandaloneOpenApiRuntime.requestOptionalPermission` 加 Robolectric 用例（未授予断言启动承载页意图且目标权限正确、已授予断言短路不拉起、未知标识回结构化错误）；给 Activity 补已请求权限断言，并补授予回调与非永久拒绝回调各一条（断言结束且不转设置）。

### t0180_test_f0003 - APK 门禁媒体断言只有正例夹具，脚本回归测不出

- 严重度：minor
- 锚点：AC-0004 的门禁脚本侧
- 位置：`scripts/verify_apk_flavors.py:158`；`tests/unit/test_verify_apk_flavors.py:81`
- 问题：新增媒体五权限集合断言与 `READ_EXTERNAL_STORAGE` 上限 32 断言，离线单测只更新了正例夹具（`MIC_PERMISSIONS` 与有界字典）；删除脚本中的媒体集合检查、或把上限比对写错，离线单测仍全绿，真实产物用例只对当前真实清单验正例，不锁定脚本判定。
- 建议：补两条负例：缺任一媒体权限与存储权限无上限时 `evaluate_standalone` 失败且失败行点名对应检查。

## 结论

- 改测方向复核：无迁就实现的改测。极简模式用例把 voice 两路由从 501 列表移除并改为状态 200 断言（`api_full_surface_test.kt:1266`），由 AC-0006 明文驱动的新语义，非实现倒逼预期；`tasks`/`vlm-profiles`/`wake-words` 的 501 加错误码断言完整保留，既有媒体流程用例（上传/列表/下载/删除）预期未动。危险模式扫描：新增测试行未检出恒真断言、删改弱化 expect、注释断言、skip/only、静默抑制、超时容差放大、条件跳过；Activity 用例人工回投拒绝回调属 Robolectric 回调仿真且断言真实回调行为，不单计危险模式，其拉起断言缺失已入 f0002。
- 本轮新发现：3 条
- 未进表的提示：系统权限弹窗与特殊设置页页面呈现按 spec 上下文区「有意不测」归真机走查，不计缺口；本审查定向重跑 `ApiFullSurfaceTest`、`PermissionFrameworkTest`、`PermissionRequestActivityTest` 三类与 `tests/unit/test_verify_apk_flavors.py` 单文件，全绿（见 AC 复验）。
- 总体判断：纯判定层、控制器映射层、极简解封、清单门禁与保留用例可信；但 AC-0005 宿主授权矩阵与 AC-0003 拉起真实分发只有替身与纯函数的间接证据，接线改坏测试仍绿，阻断 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`PermissionFrameworkTest` 验注册表四标识与逐项授予映射、未知标识回 null，控制器用例验状态端点透传与未知/缺字段求权限回 400，重跑全绿。

- AC-0002：TICK-VOID，trust_prior。缺权结构生成与控制器 403 映射有真实测试，但宿主对无权列表与下载产出 Missing 的接线无人执行（f0001），打勾证据在系统层不闭环。

- AC-0003：TICK-VOID，trust_prior。承载页已授跳过与永久拒绝转设置有真实 Activity 用例，控制器结果映射可信；真实拉起分发与请求发起无人断言（f0002），分流行为未被验证。

- AC-0004：TICK-VALID，re_verified。源码清单五项媒体权限及 `maxSdkVersion="32"` 已核对，门禁脚本新检查已入，定向重跑 `tests/unit/test_verify_apk_flavors.py` 6 条全过（含真实合并清单联动）。

- AC-0005：TICK-VOID，trust_prior。有权真实条目、音频集合、部分范围、下载字节都在宿主层改动（f0001），现有测试以假替身放行与纯 `scope()`/`canRead()` 间接证据顶替，不能支撑打勾。

- AC-0006：TICK-VALID，re_verified。极简用例保留三路由 501 与错误码、新增语音两路由不再 501，关闭极简仍 200；语音响应正文由既有非极简用例锁定，重跑全绿。

- AC-0007：TICK-VALID，re_verified。既有媒体上传/列表/下载/删除流程用例预期未改保留字段与字节断言，新增无权缺权回归用例锁定 403 不伪装 404，宿主条目构造除新增 `kind` 外未变，重跑全绿。

- 建议合并前人工抽查 trust_prior 项

coverage = 4 / 7

verdict: FAIL

## Round 2 (2026-12-12T05:57:10+08:00)

reviewed_scope: dde7365e8f85d179

### 前轮 finding 复核

- t0180_test_f0001：已消除。新增 `StandaloneAgentHostMediaTest` 与 `StandaloneAgentHostMediaPartialTest` 直调生产 `StandaloneAgentHost.listMedia/downloadMedia`，假 MediaStore 提供者只在系统边界仿真 scoped storage 可见性（`src/app/src/test/java/com/obot/app/agent/standalone_agent_host_media_test.kt:29`），未复制生产 `scope()`/`canRead()` 判定；无权列表回 Missing（`:167`）、全授权含音频条目与 `all_visible`（`:193`）、仅图片授权 `partial_visible` 且他方视频音频不存在自有项在场（`:205`）、单集合抛 SecurityException 后逐集合回退保住已授权行（`:214`，旧单 catch 清空实现下必红）、跨类 Missing 指向视频与真不存在 NotFound（`:233`、`:243`）、Android 14 部分照片选中项可下载（`:265`）断言均承重。
- t0180_test_f0002：已消除（主体）。新增 `StandaloneRuntimePermissionTest` 经真实 `StandaloneOpenApiRuntime` 执行未知/已授/未授三态并断言启动承载页意图（`src/app/src/test/java/com/obot/app/api/standalone_runtime_permission_test.kt:26`），`PermissionRequestActivityTest` 新增授予回投分支断言结束且不开启应用详情设置（`src/app/src/test/java/com/obot/app/ui/permission_request_activity_test.kt:38`），与既有永久拒绝转设置分支并存；残留子分支见 f0005。
- t0180_test_f0003：已消除。新增负例断言缺媒体权限失败行含 READ_MEDIA、上限写错失败行含 READ_EXTERNAL_STORAGE（`tests/unit/test_verify_apk_flavors.py:148`），删脚本检查或放宽上限即红；本轮重跑该文件 7 条全过。

### 本轮新发现

### t0180_test_f0004 - 部分照片夹具缺未选他人图片行且下载成功只验类型

- 严重度：minor
- 锚点：AC-0005
- 位置：`src/app/src/test/java/com/obot/app/agent/standalone_agent_host_media_test.kt:120`、`:179`、`:276`
- 问题：部分照片夹具只有被选他人图片与自有图片（`:122`），无未选他人图片行，列表「只返可选范围」中图片维度的排除与未选图片下载回 Missing 在 Android 14 路径上无承重断言；两处下载成功只断言 `Found` 类型（`:180`、`:277`），未读回字节（替身注册的 `fake-bytes` 流从未被消费），打开错误 URI 或回空流仍绿，控制器层假替身字节断言不经宿主。
- 建议：夹具补一行未选他人图片，断言列表不含它且其下载回 `Missing("media_images")`；两处 Found 后读流断言字节等于注册内容。

### t0180_test_f0005 - 授权页请求发起无断言且非永久拒绝分支未测

- 严重度：minor
- 锚点：AC-0003
- 位置：`src/app/src/test/java/com/obot/app/ui/permission_request_activity_test.kt:38`、`src/app/src/main/java/com/obot/app/ui/permission_request_activity.kt:30`
- 问题：授予与永久拒绝两条回调用例创建页面时已执行 `ActivityCompat.requestPermissions`（生产 `permission_request_activity.kt:30`），但测试从不断言已请求权限集（本仓已有 `lastRequestedPermission` 先例）；回调中 rationale 为真（非永久拒绝）只结束不转设置的分支无用例，尽管 `setShouldShowRequestPermissionRationale` 影子手段在本仓已有先例。删请求发起或改为任意拒绝都转设置，现有用例仍绿。
- 建议：创建后断言已请求权限含目标权限，并补 rationale 为真时拒绝回投只结束不转设置一条。

## 结论

- 改测方向复核：无「迁就实现」的改测。宿主逐集合回退与下载不可见候选语义对应 AC-0005 明文（部分授权保住可选条目、不可见不得伪装 404）；注册表按平台版本注册 `media_partial` 并同步更新纯逻辑断言（`permission_framework_test.kt:86` 起 sdk33/34 分列），断言锚规格而非回填实现输出；`EditionTestRuntime` 与 server 套件替身补齐的四方法与接口去默认化前的既有默认返回值一致，非弱化。危险模式扫描：测试新增行未检出恒真、删改弱化 expect、注释断言、skip/only、静默抑制、超时放大或条件跳过。
- 本轮新发现：2 条（均为 minor）
- 未进表的提示：`SPECIAL_SETTINGS`/`APP_SETTINGS` 分发分支本批无注册 spec 触达，属后续批次预留，不计缺口；系统弹窗页面呈现按上下文区「有意不测」归真机走查；定向重跑媒体宿主两类、运行时权限类、授权页类、框架类与控制器类全绿，pytest 单文件 7 条全过。
- 总体判断：前轮三条阻塞项主体均以真实执行生产路径的承重断言修复，仅剩两处子分支 minor 缺口，不阻断 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。注册表纯层分版本标识与授予映射、未知标识结构化错误、控制器状态端点用例齐备，多类重跑全绿。
- AC-0002：TICK-VALID，re_verified。无权时宿主列表与下载经假 MediaStore 产生 Missing、控制器回统一缺权结构且不伪装 404，宿主级与控制器级双层锁定。
- AC-0003：TICK-VALID，re_verified。真实运行时三态分发、承载页已授跳过、授予结束、永久拒绝转应用详情均有承重用例且重跑全绿。
- AC-0004：TICK-VALID，re_verified。清单声明核对成立，门禁新增媒体负例真红，单文件 7 条重跑全过含真实合并清单联动。
- AC-0005：TICK-VALID，re_verified。宿主级矩阵执行无权/全授权/部分授权/单集合异常/真不存在/自有项/部分照片各路径并断言 scope 与分类（媒体宿主两类重跑全绿），细部缺口记 f0004 不阻断。
- AC-0006：TICK-VALID，re_verified。极简用例保留三路由 501 与错误码、语音两路由解封，控制器类重跑全绿。
- AC-0007：TICK-VALID，re_verified。既有媒体流程预期保留，新增宿主级列表条目含 display_name/mime 结构与下载分类锁定，无权路径回归用例在位。

coverage = 7 / 7

verdict: PASS

## Round 3 (2026-12-12T06:01:08+08:00)

reviewed_scope: fa342676984ce670

### 前轮 finding 复核

- t0180_test_f0004：已消除。Android 14 夹具补未选他人图片行 `unselected.jpg`（`src/app/src/test/java/com/obot/app/agent/standalone_agent_host_media_test.kt:285`），列表断言不含该行（`:297`）且其下载回 `Missing("media_images")` 非伪装 404（`:300`），两条均承重；选中照片下载在断言 Found 后读流并精确比对字节 `fake-bytes`（`:311`），覆盖与自有项用例共用的同一 Found 开流代码路径，非换形式弱化。附带新增用例（无权下载他方音频的缺失标识契约 `:175`、全授权单集合异常时 scope 降级 `partial_visible` `:233`）断言同样承重。
- t0180_test_f0005：已消除。请求发起在永久拒绝用例创建页面后断言 `lastRequestedPermission` 含目标权限（`src/app/src/test/java/com/obot/app/ui/permission_request_activity_test.kt:77`），删改 `onCreate` 请求即红。拒绝双分支由生产回调实际调用的纯判定 `shouldOpenSettingsAfterDenial` 锁定（`src/app/src/main/java/com/obot/app/ui/permission_request_activity.kt:48` 调用、`:64` 定义，非测试侧复制逻辑），用例覆盖空拒绝、rationale 为真不转设置、rationale 为假转设置、多拒绝任一永久四态（`permission_request_activity_test.kt:62`），与 Activity 级授予回投及永久拒绝转设置用例互补。

### 本轮新发现

无新增 finding（0 条）。

## 结论

- 改测方向复核：无「迁就实现」的改测。新增断言全部锚 AC 明文（未选不可见、下载字节、请求发起、拒绝分支）；scope 按降级集合数分级（部分降级回 `partial_visible`、全降级回 `app_written_only`，`standalone_agent_host.kt:1940`）与 AC-0005「据实标明」一致并有逐条用例锁定，非就地改预期迁就输出。危险模式扫描：本轮新增测试行无恒真断言、删改弱化 expect、注释断言、skip/only、静默抑制、超时放大或条件跳过；字节断言为精确等值比对。
- 前轮 finding 复核：t0180_test_f0004、t0180_test_f0005 均已消除，见上。
- 本轮新发现：0 条
- 未进表的提示：无
- 总体判断：Round 2 两条 minor 均以承重断言真修，无新阻塞项，PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。注册表分版本标识与授予映射、未知标识结构化错误、控制器端点用例齐备，本轮六类定向重跑全绿。
- AC-0002：TICK-VALID，re_verified。无权时宿主列表与下载产生 Missing 且控制器回统一缺权结构不伪装 404，宿主级含未选照片与他方音频路径均有承重断言。
- AC-0003：TICK-VALID，re_verified。真实运行时三态分发、承载页请求发起断言、拒绝双分支纯判定与授予/永久拒绝回投用例齐备，重跑全绿。
- AC-0004：TICK-VALID，re_verified。清单声明核对成立，门禁媒体负例在位，本轮单文件重跑 7 条全过。
- AC-0005：TICK-VALID，re_verified。宿主矩阵覆盖无权、全授权、部分授权、部分照片未选行、单集合异常、真不存在与自有项，scope 与下载字节精确断言，重跑全绿。
- AC-0006：TICK-VALID，re_verified。极简用例保留三路由 501 与错误码、语音两路由解封，控制器类本轮重跑全绿。
- AC-0007：TICK-VALID，re_verified。既有媒体流程预期保留，宿主列表条目结构与下载分类、字节及无权回归路径均有承重用例锁定。

coverage = 7 / 7

verdict: PASS
