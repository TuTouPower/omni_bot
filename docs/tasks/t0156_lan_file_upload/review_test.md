# Task review t0156（reviewer_focus: 测试）

- task：`t0156_lan_file_upload`
- spec：`docs/tasks/t0156_lan_file_upload/task.md`
- diff_anchor：`dfcf7d0b3af04bbc5e1273ad67f6e6e85daafb74`
- target：`git diff dfcf7d0b3af04bbc5e1273ad67f6e6e85daafb74`
- round：1
- reviewed_at：2026-12-11T00:44:57+08:00

## Round 1 (2026-12-11T00:44:57+08:00)

reviewed_scope: fe2553718dbf0abe

静态审查：未跑 gradle/pytest。判定以暂存 diff、生产代码、测试断言与 `evidence/device_verify.json` 为准，不采信 `progress.md` 自述。

## Findings

### t0156_test_f0001 - 四类上传成功测试只触达控制器假运行时，未触达宿主 uploadFile

- 严重度：important
- 锚点：AC-0001
- 位置：`src/app/src/test/java/com/aiou/agent/api/api_full_surface_test.kt:191`、`src/app/src/test/java/com/aiou/agent/api/api_full_surface_test.kt:909`、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:2060`
- 问题：`SurfaceRuntime.uploadFile`（191-215 行）在测试内复刻宿主校验（声明长度、文件名）并合成回执，未调用生产 `StandaloneAgentHost.uploadFile`（2060-2144 行，MediaStore 写入、声明不符删行、IS_PENDING 发布、回读实际名）。四类测试（909-940 行）只断言 PDF 的 `display_name/mime_type/size_bytes`；ZIP、图片仅断言状态 200；无扩展名仅断言状态与假运行时捕获的文件名/MIME 为空，不断言回执 `mime_type=application/octet-stream` 与 `content_uri`；捕获的 `uploadedFileBytes`（77、198 行）全文件无断言，字节一致无控制器层证据。未知 MIME 的真实消毒仅有宿主单测 `sanitizeFileMime`（`file_upload_host_test.kt:97`），无端到端回执。真机证据（`evidence/device_verify.json:4-6`）覆盖 PDF/ZIP/无扩展名的大小与单一 SHA，但 ZIP、无扩展名缺 `receipt_uri/mime_type` 且未区分源/回读 SHA，图片类完全缺失。开关关闭、来源限流、审计不含内容亦无 `/v1/files` 专项测试，仅有既有泛化用例存在。
- 建议：补触达生产宿主的测试（如可注入 ContentResolver 替身或 instrumented 测试），断言四类回执全字段与落盘字节；假运行时仅保留错误码映射用途并从成功路径断言中移除复刻校验。真机补图片条目与每类回执 URI、源/回读 SHA 配对。

### t0156_test_f0002 - AC-0002 多分支只有映射层断言与拷贝异常，清理/同名/写失败无执行证据

- 严重度：important
- 锚点：AC-0002
- 位置：`src/app/src/test/java/com/aiou/agent/api/api_full_surface_test.kt:943`、`src/app/src/test/java/com/aiou/agent/agent/file_upload_host_test.kt:41`、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:2130`
- 问题：逐分支核对：(1) Content-Length 缺失/无效：控制器测试声明 0 只命中假运行时复刻逻辑（960-962 行）；HTTP 层解析 `open_api_http.kt:235、253-254` 无缺失头、非数字、负数 socket 用例，宿主校验（`standalone_agent_host.kt:2071`）无自动测试触达。(2) 文件名：只测 `dir/a.pdf` 与空名（964-969 行）；反斜杠、`"."`/`".."` 、控制字符（宿主 2074-2075 行）无用例。(3) 超限 413：真实证据仅两段——socket 声明超 256 MiB（`open_api_server_test.kt:987-1010`）与 `copyFileBounded` 小上限溢出（`file_upload_host_test.kt:51-59`）；控制器 413 是 stub 错误码映射（971-974 行）。(4) 同名保留：无自动测试，真机仅 `device_verify.json:7` 一句散文，无实际名回执原文、大小或 SHA。(5) 断流/超时/写失败/关闭监听清理不发布：`copyFileBounded` 的 TOO_LARGE/IDLE/TOTAL 异常有真实单测（41-95 行），但宿主 catch 后删未完成行（2131、2139 行）、声明不符删行（2100-2105 行）、槽位释放（2141-2143 行）均未被测；写失败与关闭监听分支零证据；真机中断仅 `device_verify.json:11` 散文结论，无查询输出。
- 建议：为 `uploadFile` 建可注入存储替身，覆盖声明不符、写失败、读取中断、超时后的删行与槽位释放；补 socket 级缺失/无效 Content-Length 与各类无效文件名用例；同名用例断言两条目并存且回执为实际名。

### t0156_test_f0003 - AC-0003 内存预算未测、总时限映射与并发槽位只有映射/散文证据

- 严重度：important
- 锚点：AC-0003
- 位置：`src/app/src/test/java/com/aiou/agent/agent/file_upload_host_test.kt:62`、`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:1179`、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:2079`
- 问题：真实触达生产的部分仅限拷贝层：空闲中断、慢速稳态、总时限中断（62-95 行，以缩短参数调真实 `copyFileBounded`）与真机 60 MiB 条目（`device_verify.json:8`，含大小/SHA/回读说明）。缺口：(1) 内存增量保持固定缓冲预算无任何测量，测试只有 3 字节与 50 个 1 字节块（42-95 行），8 KiB 缓冲（`standalone_agent_host.kt:2037`）仅静态可见。(2) 空闲测试的 `SlowStream` 睡眠后返回——拷贝在读返回后才查空闲（2042-2044 行）；真实 socket 阻塞读受 30 秒 socket 超时（`open_api_http.kt:241-244`）先行打断，与 15 秒空闲时限（2021 行）的交互无 socket 级测试，该装置掩盖阻塞语义。(3) `FILE_TOTAL_TIMEOUT` 的 408 映射（`open_api_controller.kt:1179-1180`）无 stub 用例，仅测 IDLE（测试 979-982 行）；宿主异常码到 `FILE_*` 的映射（2134-2135 行）未测。(4) 并发：BUSY 409 仅控制器 stub 映射（976-977 行），宿主单槽 CAS 与释放（2079-2081、2141-2143 行）无自动测试；health 在槽位占用期间可达仅真机散文 `device_verify.json:12`，无原始响应。(5) JSON/媒体回归：既有用例（媒体流程、50 MiB 声明拒绝、超限审计）仅确认未被删改，无本轮执行证据（`progress.md:53` 自述全量门禁待回填，本审查为静态）。
- 建议：加内存高水位对比测试或明确以固定缓冲静态论证替代并修正 AC 表述；补 TOTAL_TIMEOUT 映射、socket 级空闲/断流、真实槽位并发占用（含占用期间 health/急停）用例；全量门禁绿后回填执行证据。

### t0156_test_f0004 - AC-0004 未打勾且真机证据多为散文，与 AC 文本不一致

- 严重度：important
- 锚点：AC-0004
- 位置：`docs/tasks/t0156_lan_file_upload/task.md:31`、`docs/tasks/t0156_lan_file_upload/evidence/device_verify.json:4`
- 问题：AC-0004 在 task.md 中仍为未勾选（31 行），与「四条已打勾」前提不符。证据与 AC 文本差距：无图片条目；PDF 缺 `mime_type`，ZIP/无扩展名缺 `receipt_uri` 与 `mime_type`；PDF/ZIP/无扩展名只有单个 SHA 字段，未配对给出源文件与回读值（仅 60 MiB 条目 8 行明示回读一致）；「下载中可见」只有 `visibility`（10 行）一句结论，无查询行数据；「可打开」无打开动作证据；同名（7 行）、中断无残缺（11 行）、并发 409 与 health（12 行）、验后清理归零（13 行）均为散文字符串，无原始回执、查询输出、时间或构建标识。结构化字段只完整支持 60 MiB 一条，其余属已观察口吻的未留痕陈述。
- 建议：补结构化留证：每类回执原文与 Downloads 查询行、源/回读 SHA 配对、打开动作结果、中断与并发的原始响应、清理前后行数，并标注设备与构建版本；留证完整后重新打勾。

## 结论

- 改测方向复核：无。本轮测试 diff 为纯新增（假运行时方法、新宿主测试、新 socket 用例），未发现删断言、反转断言或把旧预期改成新实现输出。危险模式扫描：新测试无 `.skip`/`.only`、恒真断言、注释断言；问题集中在假运行时复刻生产校验与合成回执（f0001），按 mock 误用定级。
- 已确认真实触达：`OpenApiController.files` 分发与错误码映射、`copyFileBounded` 上限/空闲/总时限异常、`sanitizeFileMime`、socket 声明超 256 MiB 的 413 门禁；真机 60 MiB 条目结构最完整。宿主 `uploadFile` 本体无自动测试，AC-0001/0002 的成功落地、清理、同名、并发与真机多类回执均无足证。
- 本轮新发现：4 条（important×4）
- 未进表的提示：`evidence/device_verify.json:2` 未记录 APK 构建标识与测试时间，事后无法绑定被测版本；可作 minor 跟踪，不单独阻断。
- 总体判断：四条 AC 的打勾均无足证（AC-0004 且未打勾），FAIL。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。四类成功只测假运行时合成回执且宿主 uploadFile 零自动测试，真机缺图片、ZIP/无扩展名缺回执字段，见 f0001。
- AC-0002：TICK-VOID，re_verified。无效长度/文件名靠复刻逻辑，同名、写失败、关监听与删行清理无执行证据，仅映射与拷贝异常有测，见 f0002。
- AC-0003：TICK-VOID，re_verified。内存预算未测，总时限映射与真实槽位并发无测，空闲测试掩盖阻塞读语义，见 f0003。
- AC-0004：TICK-VOID，trust_prior。未打勾；真机证据依赖实施侧散文留痕，结构化字段不足以支撑四类回执、可打开、中断与并发结论，见 f0004。

coverage = 3 / 4

verdict: FAIL

## Round 2 (2026-12-11T01:00:00+08:00)

reviewed_scope: 35a5615247dcc2b1

静态审查：未跑 gradle/pytest。判定以暂存 diff（`git diff --cached`，锚点 `dfcf7d0b3af04bbc5e1273ad67f6e6e85daafb74`）、生产代码、测试断言与 `evidence/device_verify.json` 为准，不采信 `progress.md` 处置表自述。

## Round 1 finding 逐条复核

- t0156_test_f0001（父清单 f0001，宿主 MediaStore 执行面）：已消除。`file_upload_media_store_test.kt:177-194` 直调生产 `StandaloneAgentHost.uploadFile`（`standalone_agent_host.kt:2068-2152`），在系统边界注册内存假 MediaProvider（`:38-146,148-158`）驱动 Downloads 的 insert/openOutputStream/copy/update IS_PENDING 发布/回读实际名全链，并断言回执名与大小、Downloads 查询命中、resolver 直读字节与源一致、直删后行消失；断流孤儿清理在 `:214-221`（`ExplodingStream` 断流后重查 Downloads 无残留行）；单槽 BUSY 在 `:241-263`（首传阻塞拷贝期间第二传断言 `BUSY`，释放后首传残留行亦无）。注意口径：`listMedia`/`downloadMedia` 仅服务相册 Images/Video 集合（`standalone_agent_host.kt:1915-1951,1993-2010`），下载文件无列举/下载端点（非范围），本用例回读走 `contentResolver.openInputStream(contentUri)` 直读（`file_upload_media_store_test.kt:189`）、清理走 resolver 直删（`:193`），与生产对 Downloads 的真实访问面一致，未冒充相册路径；死 helper 问题见 f0007。四类文件在控制器层补齐（`api_full_surface_test.kt:909-946`，PDF/图片全字段、ZIP 状态+捕获字节、无扩展名状态+捕获名/MIME），未知 MIME 消毒由宿主单测锁定（`file_upload_host_test.kt:139-146`），真机 PDF/ZIP/无扩展名/60MiB 由 `evidence/device_verify.json:4-8` 支撑。
- f0002（wakeDecision 矩阵与 keep_awake 持久化）：成立。`screen_media_host_test.kt:26-61` 命中生产 `wakeDecision` 四个 when 分支全格（安全锁恒拒绝×2、滑动锁+dismiss 上滑×2、未锁亮屏 AWAKE、无滑动要求 WOKE_LOCKED×2），断言期望状态串；16 格非全枚举，缺省为同分支格（如熄屏未锁格），不影响分支覆盖。`keep_awake` 往返在 `:82-96` 经新 `LocalAgentStore` 实例+`InMemorySecretStore`（AndroidKeyStore 的系统边界替身）真实写后回读 true/false 两轮；须注明该用例绕过宿主 `setKeepAwake` 直调 `updateConfig`（生产入口 `standalone_agent_host.kt:2167-2173`），唤醒锁持有本身不在本用例触达范围。本文件未被本轮 diff 改动，屏幕区生产代码未被本轮 diff 触及，无回归面。
- f0003（batch 风险短路与步间急停）：成立。风险短路在 `api_full_surface_test.kt:778-806`（第二步 tap 风险拦截后 `stopped_at_index=1`、`RISK_BLOCKED`、执行计数锁定 2、第三步未下发）；步结果急停短路在 `:808-835`；步间停态模拟在 `:716-739`（首步后置停态，第二步在复位标志透传下未进入执行体，断言 `executed.size=1`、`batchResetFlags=[true,false]`、`EXECUTION_ABORTED`）；`resetStop` 序列在成功全批 `:634` 与各短路用例逐一断言，`open_url` 步透传在 `:741-756`（`:755` 断言写法绕但等价于精确列表相等，未弱化）。
- f0004（expect/BUSY/tap_element 执行计数）：成立。expect_package 失配在 `api_full_surface_test.kt:691-704` 断言执行计数仅增 1 且末步为 Wait；BUSY 在 `:706-713` 断言 409 且执行计数零增；batch 内 tap_element 解析失败在 `:758-775` 断言执行计数 0；单点 tap_element 在 `:487-519` 断言命中步执行计数 1 且未命中/歧义/陈旧分支类型化响应。
- f0005（通知参数捕获与缓存并发）：成立。参数捕获在 `api_full_surface_test.kt:1000-1017`（package/limit/since_ms 三参数逐一回断捕获值，DELETE 清空计数 1）；缓存并发在 `aiou_notification_cache_test.kt:42-60`（4 线程×250 次写并交错查询后断言容量上限、总量一致、按时间降序），线程内查询返回值未用、仅施压并发读路径，最终断言真实。本文件与通知生产代码未被本轮 diff 改动。
- 本文 Round 1 原 f0002/f0003（AC-0002/0003 多分支）：主干已消除，残余分支见 f0006。已补真实证据：socket 声明超 256MiB 的 413（`open_api_server_test.kt` 新增用例）、宿主断流删行与真实槽位 BUSY、`copyFileBounded` 上限/空闲/总时限（`file_upload_host_test.kt:41-95`）、总时限 408 控制器映射（`api_full_surface_test.kt:989-992`）、60MiB 生成式流固定缓冲拷贝（`:97-137`，输入生成、输出丢弃只计字节，结构上证明不随体量保留）、真机中断无残行与并发 409/health（`evidence/device_verify.json:11-12`）。
- 本文 Round 1 原 f0004（AC-0004）：已补勾。`task.md:31` 现为 `- [x]`，且 AC 文本明示可见性以 Downloads content query+content read 回读为据、Flyme 文件管理器未直接定位到测试项（与固定口径披露一致）；`evidence/device_verify.json:4-13` 覆盖四类上传及大小/SHA、同名实际名、中断无残行、并发 409 与 health、清理归零。

生产修复回归面：本轮生产 diff 仅新增文件上传面。HTTP 层 Long 解析（`open_api_http.kt:240-263`）对全路由生效但合法请求路径不变，媒体 50MiB 门限与既有 5 秒读超时不变、30 秒放宽仅文件路由（`:248-250`）；`activeSockets` 为同步集合并在 `serve` finally 移除（`:45,213,303`），停服关闭在途连接（`:90`）；宿主 diff 仅在媒体区后插入上传区，屏幕/媒体/批处理/通知生产代码未触及。测试 diff 为纯新增（`api_full_surface_test.kt` +116/-0、`open_api_server_test.kt` +25/-0，另两文件全新），无删断言/反转预期，危险模式扫描（跳过/独占/恒真/注释断言/静默降级）无命中。

## Findings

### t0156_test_f0006 - 生产修复分支与宿主参数矩阵仍缺自动测试

- 严重度：minor
- 锚点：AC-0002、AC-0003（错误码与清理分支回归防护）
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:2044-2049`、`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:86-95`；`src/app/src/test/java/com/aiou/agent/agent/file_upload_host_test.kt:13-39`
- 问题：`copyFileBounded` 对 `SocketTimeoutException` 按流逝时间归类 IDLE/TOTAL 的新分支（`:2044-2049`），无测试以抛该异常的流触达——`SlowStream` 仍为 sleep 后返回（`file_upload_host_test.kt:20-31`），只覆盖读返回后查时限路径，纯停顿被 socket 超时打断的形态无回归防护；`stop()` 关闭在途 socket 触发清理（`open_api_http.kt:90`）无在途上传中停服的 socket 级用例；宿主 `declaredBytes<=0`、文件名 `"."`/`".."`/DEL-C1、`update!=1`、非零声明不符分支（`standalone_agent_host.kt:2079-2086,2111-2119`）无宿主级参数矩阵，控制器假运行时（`api_full_surface_test.kt:191-215`）只复刻声明与路径子集；同名独立命名无自动用例，仅真机证据一句（`evidence/device_verify.json:7`）。主干路径已真实触达且上述分支逻辑静态可核，故定 minor 而非阻断。
- 建议：补抛 `SocketTimeoutException` 的拷贝流用例、在途上传停服用例、宿主参数矩阵（声明/文件名/同名双传）各一，与现有宿主用例同文件追加。

### t0156_test_f0007 - MediaStore 用例名的 list/download 措辞与死 helper 误导覆盖面

- 严重度：minor
- 锚点：AC-0001（测试可信度表述）
- 位置：`src/app/src/test/java/com/aiou/agent/agent/file_upload_media_store_test.kt:160-175,178,188`
- 问题：用例名 `upload png lands in downloads list download and delete roundtrip`（`:178`）暗示经 `listMedia`/`downloadMedia` 往返，实际该路径仅服务相册集合（`standalone_agent_host.kt:1915-1951,1993-2010`），断言走的是 Downloads 直查与 resolver 直读/直删（`:165-194`，正确口径）；`listNames()` helper（`:160-163`）定义后从未调用，`mediaId`（`:188`）与 `assertNotNull` 导入（`:18`）未用，留存易让后续读者误判覆盖面。
- 建议：删除死 helper 与未用变量/导入，或把用例名改到与 downloads 直读口径一致。

## 结论

- 改测方向复核：无。本轮测试 diff 纯新增，无删除/反转/弱化既有断言，无「迁就实现」式改测；父清单 f0002–f0005 对应用例在本轮 diff 外保持原样且生产对应面未被触及。
- 本轮新发现：2 条（minor×2，f0006–f0007），无 critical/important。
- 未进表的提示：硬件批量卫生仅提示不阻断——`standalone_agent_host.kt`、`api_full_surface_test.kt` 均超 1500 行，后续堆增量前宜按上传职责拆分；`progress.md:70` 全量门禁仍记待回填，本轮为授权静态审查，未跑 gradle/pytest，不以此判定测试失败，合并前仍须按门禁跑绿。新用例里控制器对 ZIP 仅断言状态与捕获字节、未断言回执字段（`api_full_surface_test.kt:935-936`），已由宿主层与真机证据覆盖同类字段，不单独立项。
- 总体判断：Round 1 四项主干缺口已由真实触达生产的用例与真机证据补齐，AC-0004 已补勾，父清单五项逐条成立，本轮生产修复未见既有行为面回归；残余为分支覆盖与测试卫生两项 minor，可 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。宿主 `uploadFile` 经假 MediaProvider 真实往返断言字节一致与回执名/大小（`file_upload_media_store_test.kt:177-194`），四类文件控制器类型化回执（`api_full_surface_test.kt:909-946`），未知 MIME 消毒与真机四类 SHA 证据齐备，见 f0001 复核。
- AC-0002：TICK-VALID，re_verified。socket 声明超限 413、宿主断流删行、拷贝超限/空闲/总时限异常与 400/408/409/413 控制器映射、同名与中断真机留证均有真实触达，残余分支缺口见 f0006。
- AC-0003：TICK-VALID，re_verified。60MiB 生成式流固定缓冲拷贝（`file_upload_host_test.kt:97-137`）、宿主真实单槽 BUSY（`file_upload_media_store_test.kt:241-263`）、真机 60MiB 回读 SHA 一致与占用期 health 200（`evidence/device_verify.json:8,12`），既有 JSON/媒体用例纯新增未删改。
- AC-0004：TICK-VALID，trust_prior。已补勾（`task.md:31`），依赖实施侧真机证据 `evidence/device_verify.json:4-13`（四类上传、同名、中断无残行、并发 409/health、清理归零），可见性口径已在 AC 文本明示为 Downloads content query+回读。

coverage = 3 / 4

verdict: PASS

## Round 3 (2026-12-11T01:09:19+08:00)

reviewed_scope: 2b70ad6039daf162

静态审查：未跑 gradle/pytest。判定以暂存 diff（`git diff --cached`，锚点 `dfcf7d0b3af04bbc5e1273ad67f6e6e85daafb74`）与当前生产/测试代码为准，不采信处置表自述。

## Round 2 finding 逐条复核

- t0156_test_f0006：大部消除，残余见 f0008、f0009。逐项核对：(1) `SocketTimeoutException` 归类已真触达——`file_upload_host_test.kt:147` 的 `TimeoutAfterFirstStream` 第二读抛该异常，`socket stall timeout maps to idle or total by elapsed time`（`:158-184`）以注入 `nanoTime` 迭代器双路断言 `IDLE_TIMEOUT`/`TOTAL_TIMEOUT`，命中生产 `standalone_agent_host.kt:2044` 按流逝时间归类分支；迭代器恰供三次取值，多调一次即暴露，属时钟系统边界替身，非复制生产逻辑。(2) 宿主声明/文件名矩阵已补——`file_upload_media_store_test.kt:223-237` 直调生产 `uploadFile`，声明 `0` 断言 `INVALID_CONTENT_LENGTH`，`dir/a.pdf`、`..`、`bad\u007Fname.pdf`（DEL）、`bad\u0085name.pdf`（C1）逐一断言 `INVALID_FILE_NAME` 且 `a.pdf` 未落行，命中 `standalone_agent_host.kt:2079-2086`。(3) 同名唯一化已真触达生产回读点——双传 `dup.pdf`（`file_upload_media_store_test.kt:208-221`）断言第二传回执 `dup (1).pdf` 且两行并存；后缀本身由系统边界替身 FakeMediaProvider（`:66-82`）产生，生产触达点为按 URI 回读行内实际名（`standalone_agent_host.kt:2120-2130`），宿主若沿用请求名此断言必失败，且真机 `evidence/device_verify.json:7` 同格式佐证，非假绿；精确后缀格式属替身与真机一致口径，已在此注明。(4) 停服在途用例已新增（`open_api_server_test.kt:1027-1063`），但终止判定偏弱，见 f0008；`update!=1` 与干净短读声明不符分支仍无宿主用例，见 f0009。
- t0156_test_f0007：大部消除，修不彻底见 f0010。用例名已改准为 `upload png lands in downloads and reads back by content uri`（`file_upload_media_store_test.kt:190`），不再暗示 `listMedia`/`downloadMedia` 往返；`listNames` 已删除且无残留，代之的 `downloadNames`（`:177-187`）被多处实际调用，`mediaId` 与 list/download 措辞全文零命中。仅未用导入未清干净。

Round 2 已消除项回归确认：本轮生产修复仅在文件上传面追加 `SocketTimeoutException` 归类、`nanoTime` 可注入参数（默认值不变，既有调用兼容）、accept 时登记 `activeSockets` 及 15 秒文件路由读超时对齐（`open_api_http.kt:253,444`），媒体 50 MiB 门限与既有面未动；Round 2 已验证的宿主往返/断流清理/真实单槽 BUSY（`file_upload_media_store_test.kt:190,257,283`）、控制器四类回执与错误码映射、60 MiB 固定缓冲拷贝、TOTAL 408 映射及真机证据在本轮 diff 中断言未删改、语义未被波及。测试 diff 相对 Round 2 为纯追加与新文件内改名，无删断言、无反转预期。

## Findings

### t0156_test_f0008 - 停服在途用例以 sleep 同步且终止判定含读超时假绿路径

- 严重度：minor
- 锚点：AC-0002（关闭监听时释放传输资源）
- 位置：`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:1028`（`server stop closes in-flight upload connections`，`:1033,1047-1054`）
- 问题：用例以 `Thread.sleep(300)` 代替服务端进入上传的同步信号，且 `catch (_: Exception) { true }` 把客户端 `soTimeout=3000` 的 `SocketTimeoutException` 也计为终止——若 `stop()` 回归不关在途 socket，客户端读在 3 秒超时后同样 PASS（服务端放宽读超时为 15 秒，见 `open_api_http.kt:444`）。生产 `stop()` 关 socket 代码静态可核（`open_api_http.kt:86-90`）、断流清理另有宿主用例，故仅回归防护偏弱，定 minor。
- 建议：FakeRuntime 上传入口加 latch 信号、测试 await 进入后再停服；终止只认 EOF/连接重置，`SocketTimeoutException` 必须判失败。

### t0156_test_f0009 - 声明不符干净短读与 update 未确认分支仍无宿主用例

- 严重度：minor
- 锚点：AC-0002（写入失败/不完整清理与不发布）
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:2111-2119`；`src/app/src/test/java/com/aiou/agent/agent/file_upload_media_store_test.kt:257`
- 问题：`written != declaredBytes`（干净 EOF 短读）与 `update != 1` 两分支仍未被触达：中断用例（`:257-263`）走流抛 `IOException` 的 catch 删行路径，单槽用例的 `BlockingStream` 释放后回 EOF 命中 `written==0` 的 EMPTY_FILE 分支，均不经过声明不符确认与发布确认失败分支，FakeMediaProvider 的 `update` 也始终返回命中数。相邻异常路径已证删行语义，故定 minor。
- 建议：补干净短流（声明大于实际）断言 `FILE_WRITE_FAILED` 且无残行；给替身加 update 返回 0 的开关，断言删行与错误码。

### t0156_test_f0010 - MediaStore 用例未用导入残留未清干净

- 严重度：minor
- 锚点：AC-0001（测试卫生，f0007 残余）
- 位置：`src/app/src/test/java/com/aiou/agent/agent/file_upload_media_store_test.kt:5,18`
- 问题：`import android.content.Context` 与 `import org.junit.Assert.assertNotNull` 全文除导入行外零引用，f0007 点名的 assertNotNull 仍在。仅警告级卫生问题，不阻断编译与断言。
- 建议：删除两行未用导入。

## 结论

- 改测方向复核：无。本轮为纯追加新用例与新文件内改名，未见删断言、反转预期或把旧预期改成新实现输出；危险模式扫描仅命中 f0008 的终止判定偏弱（catch-all 含读超时），无跳过/独占/恒真/注释断言。
- 本轮新发现：3 条（minor×3，f0008–f0010），无 critical/important。
- 未进表的提示：文件名校验中 `.`、反斜杠与 `<0x20` 控制字符同属 `standalone_agent_host.kt:2082-2083` 同一真值分支，已由斜杠、`..`、DEL、C1 代表点覆盖，不单独立项。
- 总体判断：f0006 四个指定子项均已真实触达生产逻辑（停服断言强度与两条相邻分支残余见 f0008/f0009），f0007 误导命名与死代码已消除、仅剩未用导入（f0010），Round 2 已消除项未被本轮生产修复波及，四条 AC 打勾均成立，可 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。宿主 `uploadFile` 经假 MediaProvider 真实往返断言回执与字节一致（`file_upload_media_store_test.kt:190-206`），四类回执与未知 MIME 消毒、`copyFileBounded` 签名默认值兼容既有断言，本轮生产修复未改该语义。
- AC-0002：TICK-VALID，re_verified。socket 声明超限 413（`open_api_server_test.kt:1003-1025`）、宿主声明/文件名矩阵含 DEL/C1（`file_upload_media_store_test.kt:223-237`）、同名双传回读实际名（`:208-221`）、断流删行与 BUSY（`:257-305`）、停服在途用例（`open_api_server_test.kt:1028-1063`，强度残余见 f0008）、超时归类双路（`file_upload_host_test.kt:158-184`）均真实触达。
- AC-0003：TICK-VALID，re_verified。60 MiB 生成式流固定缓冲拷贝、真实单槽 BUSY、总时限 408 映射与 socket 读超时对齐 15 秒均在位，既有 JSON/媒体用例纯新增未删改。
- AC-0004：TICK-VALID，trust_prior。已补勾（`task.md:31`），依赖真机证据 `evidence/device_verify.json:4-13`（四类上传、同名实际名、中断无残行、并发 409 与 health、清理归零），可见性以 Downloads content query+回读为据已在 AC 文本明示。

coverage = 3 / 4

verdict: PASS

## Round 4 (2026-12-11T01:13:47+08:00)

reviewed_scope: 0cd48f3182837c54

静态审查：未跑 gradle/pytest。判定以暂存 diff（`git diff --cached`，锚点 `dfcf7d0b3af04bbc5e1273ad67f6e6e85daafb74`）与当前生产/测试代码为准，不采信处置表自述。

## Round 3 finding 逐条复核

- t0156_test_f0008：已消除。停服在途用例（`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:1030-1068`）已弃 sleep 同步：`FakeRuntime.uploadStarted`（`:59`）在上传入口回 `countDown()`（`:110-118`，回落点在阻塞 `readBytes()` 之前），用例先以 `await(5, SECONDS)` 断言「上传应已进入拷贝」（`:1050`）再 `server.stop()`（`:1051`）。终止判定已分流（`:1052-1059`）：读回 EOF（`-1`）或连接重置类异常判真，客户端 `SocketTimeoutException`（客户端 `soTimeout=3000`，`:1036`；文件路由服务端读超时放宽至 15 秒）显式判假——若 `stop()` 回归不关在途 socket，客户端读将以超时收场并触发断言失败，旧 catch-all 的 3 秒假绿路径已封堵。全文 `Thread.sleep` 命中均为其他既有用例（等待轮询、空闲存活），本用例内零 sleep。
- t0156_test_f0009：已消除，两分支均由生产 `uploadFile` 执行用例真实触达。(1) 干净短读：`clean short read against declared length deletes the row`（`file_upload_media_store_test.kt:240-247`）声明 100 字节、实际干净 EOF 3 字节，命中生产声明不符删行分支（`standalone_agent_host.kt:2111-2113`），断言 `FILE_WRITE_FAILED` 且 Downloads 无残行；与走 `IOException` catch 的断流用例（`:290-296`）路径不同。(2) 发布确认失败：替身加 `failUpdates` 开关（`:49`、`update` 于 `:136-137` 返回 0），`pending publish acknowledgement failure deletes the row`（`:250-270`）以声明等于实际的 2 字节完整体命中 `update != 1` 分支（`standalone_agent_host.kt:2116-2118`），断言错误码与删行；完整写入排除短读/空文件分支干扰，归因确定。
- t0156_test_f0010：已消除。`file_upload_media_store_test.kt:3-24` 导入表中 `android.content.Context` 与 `assertNotNull` 已删除；以脚本逐导入词频核对，22 个导入在正文均有实际引用无一闲置；`listNames`/`mediaId` 全文零命中，新增两用例的局部变量（替身、provider/info、result）均被断言或清理路径使用，无残留变量。

Round 3 已消除项与 socket 登记时点修正回归确认：生产登记在 `accept` 成功后立即入集（`open_api_http.kt:143`，先于设读超时与投递工作池，注释 `:141-142`），`stop()` 关闭快照（`:90`）由此覆盖排队未进 `serve` 的连接；拒绝路径先出集再回 503（`:149`）、执行异常出集并关闭（`:152`）、`serve` finally 出集（`:306`），与停服关闭形成闭环。既有断言未被波及：媒体 50 MiB 拒绝（`open_api_server_test.kt:981-1002`）、文件 413（`:1005-1027`）、过载 503 与拒绝计数（`:1299-1321`）、空闲存活与 accept 失败停监听（`:1324-1383`，仅成功 accept 登记，失败脚本不入集）语义均未改，`@After` 的 `stop()`（`:359-364`）亦随之能回收跨用例残留连接。Round 3 已验证项在本轮 diff 断言未删改：宿主往返（`file_upload_media_store_test.kt:190-206`）、同名双传（`:209-221`）、声明/文件名矩阵含 DEL/C1（`:224-237`）、断流删行（`:290-296`）、真实单槽 BUSY（`:317-338`）、socket 停顿双路归类（`file_upload_host_test.kt:158-184`）、60 MiB 固定缓冲（`:97-137`）、控制器四类回执与错误码映射（`api_full_surface_test.kt:910-993`）及真机证据（`evidence/device_verify.json:4-13`）全部在位。两个既有测试文件相对锚点为纯新增（`api_full_surface_test.kt` +116/-0、`open_api_server_test.kt` +83/-0），新测试文件全文无 `.skip`/`.only`、恒真或注释断言。

## Findings

无新 finding（0 条，f0011 不启用）。

## 结论

- 改测方向复核：无。本轮为新用例纯追加与未用导入删除，未见删断言、反转预期、弱化断言或把旧预期改成新实现输出；危险模式扫描仅确认 f0008 原 catch-all 已按建议分流（SocketTimeoutException 判假）。
- 本轮新发现：0 条（无 critical/important/minor 新增）。
- 未进表的提示：本轮为授权静态审查，未跑 gradle/pytest，不以未执行判定测试失败；合并前全量门禁跑绿要求不变。
- 总体判断：Round 3 三条 minor（f0008 停服判定、f0009 两条相邻分支、f0010 卫生残余）均已真实修复，socket 登记时点修正不波及既有断言，四条 AC 打勾成立，可 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。宿主 `uploadFile` 经内存假 MediaProvider 真实往返断言回执名/大小与回读字节一致（`file_upload_media_store_test.kt:190-206`），四类文件类型化回执（`api_full_surface_test.kt:910-946`）、未知 MIME 消毒（`file_upload_host_test.kt:187-193`）与真机四类证据齐备。
- AC-0002：TICK-VALID，re_verified。socket 声明超限 413（`open_api_server_test.kt:1005-1027`）、宿主声明/文件名矩阵（`file_upload_media_store_test.kt:224-237`）、同名双传（`:209-221`）、干净短读删行（`:240-247`）、发布失败删行（`:250-270`）、断流删行（`:290-296`）、停服在途 latch 同步与读超时分流（`open_api_server_test.kt:1030-1068`）、超时双路归类（`file_upload_host_test.kt:158-184`）均真实触达生产逻辑。
- AC-0003：TICK-VALID，re_verified。60 MiB 生成式流固定缓冲拷贝（`file_upload_host_test.kt:97-137`）、真实单槽 BUSY（`file_upload_media_store_test.kt:317-338`）、总时限 408 映射（`api_full_surface_test.kt:989-992`）、文件路由 15 秒读超时对齐（`open_api_http.kt:253`），既有 JSON/媒体用例纯新增未删改，socket 登记修正未改其断言语义。
- AC-0004：TICK-VALID，trust_prior。已补勾（`task.md:31`），依赖实施侧真机证据 `evidence/device_verify.json:4-13`（四类上传、同名实际名、中断无残行、并发 409 与 health、清理归零），可见性以 Downloads content query+回读为据已在 AC 文本明示。

coverage = 3 / 4

verdict: PASS

## Round 5 (2026-12-11T01:18:14+08:00)

reviewed_scope: 6b892a546ab375ee

静态审查：未跑 gradle/pytest。判定以暂存 diff（`git diff --cached`，锚点 `dfcf7d0b3af04bbc5e1273ad67f6e6e85daafb74`）与当前生产/测试代码为准，不采信处置表自述。本轮增量为 `stop()` 二次快照修复（生产小改）与既有测试面不变，复核重点为该修复是否波及既有停服断连/socket 语义断言及 Round 1–4 已消除项是否回退。

## 本轮增量与回归复核

- `stop()` 二次快照（`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:86-103`）：首次快照关闭在前（`:90`），`shutdownNow()` 后二次快照关闭并清登记（`:91-94`），共用 `closeActiveSockets`（`:99-103`，同步集合内快照、逐个 `runCatching { socket.close() }`、二次调用时清登记）。对既有断言无波及：(1) 二次关闭已关闭 socket 为幂等 no-op，`serve()` finally 的出集+关闭（`:314-315`）与拒绝路径的出集+`rejectOverloaded` 关闭（`:155-158,211-212`）语义未改；关池后迟到登记的连接走拒绝关闭路径确定性关闭，不改变回执/审计/拒绝计数口径。(2) 既有停服在途用例（`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:1030-1068`）原样在位：latch 同步断言进入上传（`:1050`）后 `stop()`（`:1051`），EOF/连接重置判真、客户端 `SocketTimeoutException` 判假（`:1052-1059`），停服后新连被拒（`:1061-1067`）——二次快照只多关间隙内登记的 socket 并清登记，不改变该用例的终止判定与新连拒绝语义。(3) 测试面相对锚点与 Round 4 一致：`api_full_surface_test.kt` +116/-0、`open_api_server_test.kt` +83/-0、新增 `file_upload_media_store_test.kt`/`file_upload_host_test.kt` 两文件，本轮无测试改动，四测试文件危险模式扫描（`.skip`/`.only`/`@Ignore`/恒真/注释断言/静默降级）无命中。
- Round 1–4 已消除项未回退（逐项以现行测试断言核对）：媒体宿主往返（`file_upload_media_store_test.kt:190-206`，Downloads 直查+resolver 直读字节一致）、断流孤儿删行（`:272,290-296`，`ExplodingStream` 断流后重查无残留）、真实单槽 BUSY（`:317-338`，第二传断言 `BUSY` 于 `:332`）、同名双传回读实际名（`:209-221`，`dup (1).pdf` 于 `:219-220`）、声明/文件名矩阵含 DEL/C1（`:224-237`）、干净短读删行（`:240-247`）、发布确认失败删行（`:250-270`，`failUpdates` 开关 `:49,137`）；拷贝时限（`file_upload_host_test.kt:158-184`，`SocketTimeoutException` 双路归类 IDLE/TOTAL；60 MiB 生成式流固定缓冲 `:97-139`、未知 MIME 消毒 `:187-192`）；声明门禁与错误码映射（socket 声明超限 413 `open_api_server_test.kt:1005-1027`、控制器 TOTAL_TIMEOUT 408 映射 `api_full_surface_test.kt:989-992`、四类回执 `:910-946`）；通知参数捕获（`api_full_surface_test.kt:1000-1017`，package/limit/since_ms 逐一回断）与缓存并发（`src/app/src/test/java/com/aiou/agent/service/aiou_notification_cache_test.kt:45-56`，多线程写查后断言总量与降序）；决策矩阵（`src/app/src/test/java/com/aiou/agent/agent/screen_media_host_test.kt:26-61`，`wakeDecision` 四分支期望状态、`keep_awake` 写后回读 `:82-96`）。上述文件除既有纯新增外无删断言/反转预期，屏幕/通知对应生产面不在本轮暂存 diff 内。

## Findings

无新 finding（0 条，f0011 不启用）。

## 结论

- 改测方向复核：无。本轮测试面不变（相对锚点纯新增、与 Round 4 numstat 一致），未见删断言、反转预期、弱化断言或把旧预期改成新实现输出；唯一生产增量 `stop()` 二次快照（`open_api_http.kt:93-94,99-103`）未改变既有停服/socket 断言语义。
- 本轮新发现：0 条（无 critical/important/minor 新增）。
- 未进表的提示：二次快照覆盖的「首次快照至关池间隙内登记」窄窗本身无确定性回归用例（触发靠调度间隙，复现需注入钩子），但其执行体与在途停服已测的首次快照共用同一 `closeActiveSockets`（`open_api_http.kt:99-103`），且关池后迟到连接有拒绝关闭兜底（`:155-158`），不单独立项；本轮为授权静态审查，未跑 gradle/pytest，不以未执行判定测试失败，合并前全量门禁跑绿要求不变。
- 总体判断：`stop()` 二次快照修复闭合登记窄窗且不波及既有停服断连/socket 语义断言，Round 1–4 已消除项（媒体宿主往返/孤儿/BUSY、拷贝时限、声明门禁、通知参数与并发、决策矩阵）均未回退，四条 AC 打勾成立，可 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。宿主 `uploadFile` 经内存假 MediaProvider 真实往返断言回执名/大小与回读字节一致（`file_upload_media_store_test.kt:190-206`），四类文件类型化回执（`api_full_surface_test.kt:910-946`）、未知 MIME 消毒（`file_upload_host_test.kt:187-192`）与真机四类证据齐备，本轮生产增量未改该语义。
- AC-0002：TICK-VALID，re_verified。socket 声明超限 413（`open_api_server_test.kt:1005-1027`）、宿主声明/文件名矩阵（`file_upload_media_store_test.kt:224-237`）、同名双传（`:209-221`）、干净短读删行（`:240-247`）、发布失败删行（`:250-270`）、断流孤儿删行（`:290-296`）、停服在途 latch 同步与读超时分流（`open_api_server_test.kt:1030-1068`）、超时双路归类（`file_upload_host_test.kt:158-184`）均真实触达；`stop()` 二次快照清登记（`open_api_http.kt:93-94`）只增关间隙连接，不改变上述断言。
- AC-0003：TICK-VALID，re_verified。60 MiB 生成式流固定缓冲拷贝（`file_upload_host_test.kt:97-139`）、真实单槽 BUSY（`file_upload_media_store_test.kt:317-338`）、总时限 408 映射（`api_full_surface_test.kt:989-992`）均在位，既有 JSON/媒体用例纯新增未删改，二次快照未改其断言语义。
- AC-0004：TICK-VALID，trust_prior。已打勾（`task.md:31`），依赖实施侧真机证据 `evidence/device_verify.json:4-13`（四类上传、同名实际名、中断无残行、并发 409 与 health、清理归零），可见性以 Downloads content query+回读为据已在 AC 文本明示。

coverage = 3 / 4

verdict: PASS
