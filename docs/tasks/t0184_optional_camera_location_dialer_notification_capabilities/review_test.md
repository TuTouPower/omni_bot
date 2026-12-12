# Task review t0184（reviewer_focus: 测试）

- task：`t0184_optional_camera_location_dialer_notification_capabilities`
- spec：`docs/tasks/t0184_optional_camera_location_dialer_notification_capabilities/task.md`
- diff_anchor：`e2d36f515111589be3c233b2ac135e93e8d186a2`
- target：`git diff e2d36f515111589be3c233b2ac135e93e8d186a2`
- round：1
- reviewed_at：2026-12-12T07:11:46+08:00

reviewed_scope: 37020f40d02d7e8c

## Findings

### t0184_test_f0001 - AC-0003 服务关闭判定与精度/时间戳字段无断言

- 严重度：minor
- 锚点：AC-0003（定位服务关闭返回不可用；经纬度、精度与时间戳齐备）
- 位置：`src/app/src/test/java/com/obot/app/agent/standalone_agent_host_device_caps_test.kt:94`、`src/app/src/test/java/com/obot/app/api/api_full_surface_test.kt:1297`
- 问题：宿主层定位用例经取数器接缝回 `Located`，生产侧服务关闭分支（`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:2728`）从未被执行到，删该分支测试仍绿；控制器定位用例只断言经纬度，`Located` 传入的精度与时间戳未断言，删控制器 `accuracy_meters`/`time_ms` 输出（`open_api_controller.kt:1375`）测试仍绿。服务关闭当前仅在控制器替身层以预置 `Unavailable` 验证映射（503），非生产判定。现行实现经查证正确，故为覆盖补强而非行为缺陷。
- 建议：宿主层置定位服务关闭态断言 `Unavailable` 且取数器零调用；控制器定位用例补精度与时间戳断言。

### t0184_test_f0002 - AC-0005 已开启列表、授权目标与引导文案无断言

- 严重度：minor
- 锚点：AC-0005（开启时返回真实通知列表；目标为通知使用权页；引导文案为「欧宝通知读取」）
- 位置：`src/app/src/test/java/com/obot/app/api/standalone_runtime_permission_test.kt:98`、`src/app/src/test/java/com/obot/app/api/permission_framework_test.kt:102`、`src/app/src/test/java/com/obot/app/api/api_full_surface_test.kt:1346`
- 问题：运行时通知用例只测未开启的 `Missing`；已开启并查询缓存的分支（`src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:345`）无测试触达，控制器已开启用例仍经替身回空列表与 `permission_granted=false` 载荷（`api_full_surface_test.kt:214`、断言在 `:1331`），只验证透传。缺权响应只断言 `auth_type`，未断言 `auth_target` 与 hint；框架用例对通知规格只断言授权类型，未像 `files_all` 那样断言目标（对照 `permission_framework_test.kt:105`）。测试树无「欧宝通知读取」字样。现行实现查证正确（hint 含该文案、目标为通知使用权页设置动作）。
- 建议：镜像 `files_all` 补 `auth_target` 断言；缺权用例补 hint 文案断言；为已连接态留可控接缝后补缓存种子列表用例。

### t0184_test_f0003 - AC-0001 门禁未守 CAMERA 与 neverForLocation 且新校验无负例

- 严重度：minor
- 锚点：AC-0001（合并清单含 CALL_PHONE 与 CAMERA；BLUETOOTH_SCAN 仍声明 neverForLocation）
- 位置：`scripts/verify_apk_flavors.py:182`、`scripts/verify_apk_flavors.py:98`、`tests/unit/test_verify_apk_flavors.py:82`
- 问题：APK 门禁新增仅校验 `CALL_PHONE` 与定位不限版本；`CAMERA` 无校验，蓝牙校验只查 `BLUETOOTH_SCAN` 存在性、不查 `neverForLocation` 标记。单测夹具权限列表不含 `CAMERA` 且清单构造无法表达该标记（`test_verify_apk_flavors.py:54`），夹具仍断言通过，删 `CAMERA` 或删标记门禁不会变红；新校验亦无缺失 `CALL_PHONE`/定位带上限的负例。合并清单实物查证四项齐备，现行行为正确，缺口为回归守卫。
- 建议：门禁补 `CAMERA` 与 `neverForLocation` 校验，单测补对应缺失与限版本负例。

### t0184_test_f0004 - AC-0006 新规格授予状态回读无生产路径用例

- 严重度：minor
- 锚点：AC-0006（四类能力注册在框架权限状态视图中，状态查询可回读授予状态）
- 位置：`src/app/src/test/java/com/obot/app/api/standalone_runtime_permission_test.kt:61`、`src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:277`
- 问题：注册表用例只断言新规格 id 与通知授权类型，状态回读的通用机制用例以测试自供判定函数驱动（`permission_framework_test.kt:122`），未触达生产运行时判定；运行时状态用例只覆盖通讯录/短信/全文件。新增的通知使用权已连接态特殊判定分支（`standalone_open_api_runtime.kt:277`）无调用，相机/定位/拨号三项在授予前后的状态变化亦无断言，该分支写错不会变红。注册本身与通用机制有覆盖，现行实现查证正确。
- 建议：运行时状态用例补相机/定位/拨号授予前后回读及通知项默认未开启态断言。

### t0184_test_f0005 - AC-0002/AC-0004 失败映射分支无控制器用例

- 严重度：minor
- 锚点：AC-0002（拍照失败返回结构化错误）、AC-0004（拨号拉起语义）
- 位置：`src/app/src/test/java/com/obot/app/api/api_full_surface_test.kt:1269`、`src/app/src/test/java/com/obot/app/api/open_api_controller.kt:1363`、`src/app/src/test/java/com/obot/app/api/open_api_controller.kt:1393`
- 问题：新增控制器用例覆盖成功与缺权、定位不可用、号码无效映射，未覆盖拍照 `Failed` 与拨号 `LaunchFailed` 两分支；宿主拍照失败用例只断言密封类型（`standalone_agent_host_device_caps_test.kt:78`），未断言失败文案或无文件生成，未授权不产文件仅由后端零调用间接证明。现行映射实现查证存在。
- 建议：控制器用例补两失败分支的状态码与错误码断言；宿主失败用例补目标目录无新增文件断言。

## 结论

- 改测方向复核：无迁就实现的改测。框架用例排除通知规格的过滤对应 AC-0005 规定的 `special_settings` 新规格；通知替身改随密封结果接口为契约变更的必然适配，并新增缺权 403 断言（`api_full_surface_test.kt:1346`），方向与规格一致。
- 本轮新发现：5 条，均为 minor（子句级断言与门禁守卫补强）；无 AC 完全无测试、无假绿。接缝核查：拍照后端与定位取数器属声明的系统边界替身，权限判定、落盘与意图分发仍为生产逻辑执行，其中取数器接缝整体替换内部取数实现，其程序选择/超时/坐标映射不在自动覆盖内（与可测试性声明的真机走查口径一致）。拨号意图断言承重：未授权时断言无任何已启动活动、授权后断言动作与目标号码精确值（`standalone_agent_host_device_caps_test.kt:108`）。危险模式扫描：新增测试行无恒真断言、无跳过/独占、无注释断言、无弱化旧断言、无阈值掩盖。
- 复跑证据：`pytest tests/unit/test_verify_apk_flavors.py -q` 7 passed；Gradle 定向类 `StandaloneAgentHostDeviceCapsTest`、`ApiFullSurfaceTest`、`PermissionFrameworkTest`、`StandaloneRuntimePermissionTest`、`BlePermissionsTest` 及 `OpenApiServerTest`、`BoardScannerTest` 均 BUILD SUCCESSFUL。
- 未进表的提示：宿主测试类注释称接缝为既有接缝，与本轮新增事实不符（`standalone_agent_host_device_caps_test.kt:23` 对照生产新增点 `standalone_agent_host.kt:197`），纯注释问题；预存条件跳过（`tests/unit/test_verify_apk_flavors.py:293`）不在本轮 diff 内，本机重跑未触发。
- 总体判断：无未解决 critical/important，六条 AC 均有真实测试或实物查证支撑且复跑通过，finding 为不阻断的覆盖补强。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。合并清单实测含 CALL_PHONE、CAMERA、定位两项不限版本、neverForLocation 标记齐备，门禁单测复跑通过（守卫缺口见 f0003）。
- AC-0002：TICK-VALID，re_verified。宿主用例验证授权落盘字节一致、未授权后端零调用、后端失败回结构化失败密封（`standalone_agent_host_device_caps_test.kt:54`）。
- AC-0003：TICK-VALID，re_verified。宿主验证无权缺权及粗/精取数分流，控制器验证定位、缺权与不可用映射（`standalone_agent_host_device_caps_test.kt:87`、`api_full_surface_test.kt:1269`），子句断言缺口见 f0001。
- AC-0004：TICK-VALID，re_verified。宿主验证无效号码、缺权不启动活动、授权后真实拨号意图动作与号码（`standalone_agent_host_device_caps_test.kt:108`）。
- AC-0005：TICK-VALID，re_verified。运行时与控制器验证未开启缺权结构与授权类型（`standalone_runtime_permission_test.kt:98`、`api_full_surface_test.kt:1346`），已开启分支与文案断言缺口见 f0002。
- AC-0006：TICK-VALID，re_verified。注册表 id 与授权类型断言、通用状态机制用例及蓝牙/板扫描回归类复跑通过（`permission_framework_test.kt:85`），新规格回读缺口见 f0004。

coverage = 6 / 6

verdict: PASS

## Round 2 (2026-12-12T07:19:16+08:00)

reviewed_scope: 1b63610021886bae

## Findings

### t0184_test_f0006 - AC-0005/AC-0006 生产通知已开启分支与通知授予正值仍不可达

- 严重度：minor
- 锚点：AC-0005（开启时返回真实通知列表）、AC-0006（状态查询可回读授予状态）
- 位置：`src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:350`、`src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:277`、`src/app/src/test/java/com/obot/app/api/api_full_surface_test.kt:1350`
- 问题：Round 1 f0002/f0004 部分未修。控制器替身 Ready 已补内容断言，但断言的是替身空列表，生产已开启分支（已连接判定后查缓存组装条目）在任何测试中仍未触达，全测试树无监听服务连接态的置位手段；通知规格授予态只断言了未开启负值与权限串，删掉运行时特殊判定分支后负值断言不变红，正值回读仍无守卫。实现查证正确，属残留覆盖缺口。
- 建议：为连接状态留测试接缝或在测试中置位，补缓存种子非空列表与授予正值断言。

### t0184_test_f0007 - AC-0001 门禁负例不完整（标记缺失、限版本、缺拨号）

- 严重度：minor
- 锚点：AC-0001（定位不限版本、BLUETOOTH_SCAN 仍声明 neverForLocation、含 CALL_PHONE）
- 位置：`tests/unit/test_verify_apk_flavors.py:193`、`scripts/verify_apk_flavors.py:195`
- 问题：Round 1 f0003 部分未修。门禁脚本已补 CAMERA 与 neverForLocation 校验，负例现覆盖 CAMERA 缺失与扫描权限整体缺失；但扫描权限存在而无标记、定位权限带 maxSdkVersion=30、CALL_PHONE 缺失三类负例仍无，清单构造无法表达无标记节点。删定位不限版本校验或把标记校验弱化为存在性校验，现行测试仍绿。脚本实现查证正确。
- 建议：补无标记扫描节点、定位限版本、缺 CALL_PHONE 三负例。

### t0184_test_f0008 - AC-0002 宿主拍照失败不产文件仍仅间接证明

- 严重度：minor
- 锚点：AC-0002（未授权不产生拍照文件；拍照失败不产生伪路径）
- 位置：`src/app/src/test/java/com/obot/app/agent/standalone_agent_host_device_caps_test.kt:55`、`src/app/src/test/java/com/obot/app/agent/standalone_agent_host_device_caps_test.kt:79`
- 问题：Round 1 f0005 的映射部分已修（见复核），宿主层残留未补：失败用例只断言密封类型，未断言失败文案与无文件生成；未授权用例只断言后端零调用，未直接断言目录无新增文件。现行生产逻辑为取字节后才写文件，间接证据成立。
- 建议：两用例补下载目录文件清单前后对比断言。

## 结论

- 前轮 finding 复核：f0001 已消除（新增服务关闭宿主用例真实触达判定分支且取数器零调用、精度与时间戳在宿主与控制器两层均有断言，`standalone_agent_host_device_caps_test.kt:107`、`api_full_surface_test.kt:1316`）；f0002 修不彻底（auth_target 精确断言与引导文案断言已补，`api_full_surface_test.kt:1373`，替身 Ready 改为 granted=true 并补 guidance 与空表断言，但生产已开启分支仍不可达，残留见 f0006）；f0003 修不彻底（CAMERA 与标记校验及两负例已补，`verify_apk_flavors.py:186`、`test_verify_apk_flavors.py:193`，三类负例仍缺，残留见 f0007）；f0004 基本消除（相机/精确定位/粗略定位/拨号四项授予前后正反值与权限串均经生产状态路径断言，`standalone_runtime_permission_test.kt:98`，通知正值残留并入 f0006）；f0005 映射部分已消除（拍照失败 500 与拨号拉起失败 500 均补状态码与错误码断言，`api_full_surface_test.kt:1272`，宿主无文件断言残留见 f0008）。无换形式弱化：新增断言均为精确值或状态码，hint 子串断言对应文案包含关系属恰当口径。
- 改测方向复核：无。Ready 替身由 granted=false 改为 true 与旧断言反转，系密封契约语义变更（Ready 即已授权）的规格驱动修正且同步补强内容断言，非迁就实现；定位服务关闭用例经系统影子真实置位，非跳过。
- 本轮新发现：3 条（f0006、f0007、f0008），均为前轮 minor 的残留子项，无新 critical/important。
- 未进表的提示：无
- 总体判断：五条前轮 finding 中三条已消除或基本消除，三条残留均为覆盖补强级 minor，现行实现查证正确且定向复跑全绿，仍可 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。门禁脚本新增 CAMERA 与 neverForLocation 校验，合并清单实物四项齐备，门禁单测 8 passed（负例残留见 f0007）。
- AC-0002：TICK-VALID，re_verified。宿主落盘字节与失败密封、控制器失败 500 映射均有断言并复跑通过（`api_full_surface_test.kt:1272`）。
- AC-0003：TICK-VALID，re_verified。服务关闭宿主判定真实触达、精度与时间戳双层断言齐备（`standalone_agent_host_device_caps_test.kt:112`）。
- AC-0004：TICK-VALID，re_verified。缺权零启动、真实拨号意图与井号编码、拉起失败映射均有断言（`standalone_agent_host_device_caps_test.kt:126`）。
- AC-0005：TICK-VALID，re_verified。缺权 auth_target 与引导文案、Ready 内容与 guidance 均有断言（`api_full_surface_test.kt:1373`），生产已开启分支残留见 f0006。
- AC-0006：TICK-VALID，re_verified。新五规格状态回读正反值经生产路径断言（通知仅负值）且蓝牙/板扫描回归复跑通过（`standalone_runtime_permission_test.kt:98`）。

coverage = 6 / 6

verdict: PASS

## Round 3 (2026-12-12T07:22:52+08:00)

reviewed_scope: 3e7262f184e8a963

## Findings

### t0184_test_f0009 - AC-0005 已开启列表的非空条目字段映射无断言

- 严重度：minor
- 锚点：AC-0005（开启时返回真实通知列表）
- 位置：`src/app/src/test/java/com/obot/app/api/standalone_runtime_permission_test.kt:152`
- 问题：本轮新增的已连接用例经真实服务生命周期触达了生产已开启分支，但缓存为空，只断言 Ready 类型、permission_granted 与 guidance，通知条目组装循环（`src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:354`）在空表下从未迭代，条目 id/包名/标题/正文/时间字段映射删改不会变红；缓存查询本身另有既有单测，缺口仅在该组装胶水。
- 建议：连接前向缓存种子一条记录，断言返回条目的五字段与种子一致。

## 结论

- 前轮 finding 复核：f0006 基本消除（经 Robolectric 服务生命周期真实建立连接态，生产 Ready 分支与通知授予正值、guidance 空值均有断言且 finally 真实断开清理，`standalone_runtime_permission_test.kt:152`；非空条目映射残留见 f0009）；f0007 已消除（无标记扫描、缺 CALL_PHONE、定位限版本三负例齐备，`tests/unit/test_verify_apk_flavors.py:218`）；f0008 已消除（拍照失败用例补下载目录清单前后对比断言，`standalone_agent_host_device_caps_test.kt:83`；未授权不产文件仍由后端零调用间接证明）。
- 改测方向复核：无。连接态经生产生命周期入口建立而非反射改私有字段，负例均为新增独立用例，无弱化或换形式弱化。
- 本轮新发现：1 条（f0009，minor）。
- 未进表的提示：无
- 总体判断：三条前轮 minor 中两条真修、一条基本消除，残留仅为空转组装循环的非空断言补强，不阻断 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。门禁负例补齐无标记、缺 CALL_PHONE 与限版本三类，门禁单测 8 passed 且合并清单四项齐备。
- AC-0002：TICK-VALID，re_verified。拍照失败用例补目录清单不变断言，宿主与控制器用例复跑通过（`standalone_agent_host_device_caps_test.kt:79`）。
- AC-0003：TICK-VALID，re_verified。服务关闭判定与精度/时间戳断言保持，本轮定向复跑通过。
- AC-0004：TICK-VALID，re_verified。拨号意图与失败映射断言保持，本轮定向复跑通过。
- AC-0005：TICK-VALID，re_verified。真实连接生命周期下 Ready 分支、授予正值与 guidance 断言齐备（`standalone_runtime_permission_test.kt:152`），非空条目映射见 f0009。
- AC-0006：TICK-VALID，re_verified。通知授予正值经真实连接态断言回读为真，五规格正反值闭环（`standalone_runtime_permission_test.kt:168`）。

coverage = 6 / 6

verdict: PASS

## Round 4 (2026-12-12T07:24:33+08:00)

reviewed_scope: 6f4583cfe8efba18

## Findings

无本轮新发现。

## 结论

- 前轮 finding 复核：f0009 已消除。连接态用例在真实连接建立后向缓存种子一条五字段互异的记录（`standalone_runtime_permission_test.kt:158`），Ready 条目的 id、package、title、text、posted_at_ms 逐项精确断言（`:172`），任一映射改名或错位均变红；清理真实闭环——finally 先清缓存、再经生产生命周期断开连接并销毁服务，断言失败时连接态同样被清理，相邻缺权用例的未连接前置不受污染。无换形式弱化：全部为精确等值断言，无存在性或子串降级。
- 改测方向复核：无。种子写入对象为缓存存储本身，断言对象为生产运行时组装的响应 JSON，属补强既有行为断言，未改判定口径。
- 本轮新发现：0 条。
- 未进表的提示：无
- 总体判断：Round 3 唯一残留 minor 已真修，全部 finding 闭环，六条 AC 复跑通过，可 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。门禁负例与合并清单四项齐备结论保持，前轮已复跑通过。
- AC-0002：TICK-VALID，re_verified。拍照落盘、失败不留文件与控制器映射断言保持。
- AC-0003：TICK-VALID，re_verified。服务关闭判定与精度/时间戳断言保持。
- AC-0004：TICK-VALID，re_verified。拨号意图、编码与失败映射断言保持。
- AC-0005：TICK-VALID，re_verified。连接态 Ready 五字段映射精确断言且清理闭环，定向类复跑通过（`standalone_runtime_permission_test.kt:152`）。
- AC-0006：TICK-VALID，re_verified。通知授予正值与五规格正反值闭环保持（`standalone_runtime_permission_test.kt:183`）。

coverage = 6 / 6

verdict: PASS
