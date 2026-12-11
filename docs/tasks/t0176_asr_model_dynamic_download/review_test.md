# Task review t0176（reviewer_focus: 测试）

- task：`t0176_asr_model_dynamic_download`
- spec：`docs/tasks/t0176_asr_model_dynamic_download/task.md`
- diff_anchor：`02451025df49f276be93136f0153aa4954dab20d`
- target：`git diff 02451025df49f276be93136f0153aa4954dab20d`
- round：1
- reviewed_at：2026-12-11T21:33:27+08:00

reviewed_scope: 5592b62844f372cd

## Findings

### t0176_test_f0001 - AC-0002 真实 provider 未下载错误与 asset fallback 无测试支撑

- 严重度：important
- 锚点：AC-0002（`ready=false` 详情明确未下载、引擎走「模型未下载」明确错误、包内资产 fallback 仍可就绪）
- 位置：`src/app/src/test/java/com/obot/app/voice/AsrAssetProviderDownloadTest.kt:29-39` 仅就绪例；`src/app/src/test/java/com/obot/app/voice/OfflineAsrEngineTest.kt:96-104` 以 Fake provider 抛 `MISSING_ASSETS`；生产分支 `src/app/src/main/java/com/obot/app/voice/offline_asr_engine.kt:69-72` 与 `:90-96` 在 `src/app/src/test` 全仓 grep `MODEL_NOT_DOWNLOADED` 零命中；`docs/tasks/t0176_asr_model_dynamic_download/evidence/device_verify.json:14` 仅记设置页未下载文字，`:13-18` 无未下载时收音记录、无 fallback 记录
- 问题：AC-0002 后两分句无任何真实验证：真实 `ApkAsrAssetProvider.status()` 的 `ready=false`+详情、`ensureReady()` 抛 `MODEL_NOT_DOWNLOADED` 后引擎返回该结构化错误、以及包内资产 fallback 复制就绪三条路径均未被测试或设备记录触达。引擎测试只证明 Fake 抛任意 `AsrAssetException` 时引擎不静默吞错，不证明新错误码与真实 provider 接线；设备新鲜态文字只支撑 `status` 一侧。若 `:90-96` 抛错分支或 fallback 复制顺序回归，全量套件仍可全绿，用户侧重新出现静默空转录或状态误报。
- 建议：补真实 provider 的 Robolectric 用例：空目录且无包内模型资产时断言 `status().ready==false` 且详情含未下载、`ensureReady()` 抛 `MODEL_NOT_DOWNLOADED`、经真实 provider 的 `OfflineAsrEngine.transcribe` 返回 `Failure(MODEL_NOT_DOWNLOADED)`；fallback 用资产替身或等价注入证明包内资产存在时可就绪。

### t0176_test_f0002 - 进度回调递增断言过弱

- 严重度：minor
- 锚点：AC-0003（进度回调递增）
- 位置：`src/app/src/test/java/com/obot/app/voice/AsrModelDownloaderTest.kt:76-84`（`assertTrue(progressValues.isNotEmpty())` + `assertEquals(100, progressValues.last())`）；生产中途回调 `src/app/src/main/java/com/obot/app/voice/asr_model_downloader.kt:51` 与终值回调 `:62`
- 问题：成功例只验非空与终值 100，未验递增；删去中途回调只保留终值回调时本例仍通过。非假绿：取消例（`AsrModelDownloaderTest.kt:110-127`）依赖中途 `onProgress` 置位取消标志，间接证明流式中途回调存在，故仅为断言强度缺口。
- 建议：对 300000 字节 payload 追加 `zipWithNext` 单调递增断言，并断言存在小于 100 的中间值。

### t0176_test_f0003 - `downloadModel()` 已就绪短路分支未被 provider 测试触达

- 严重度：minor
- 锚点：AC-0003（已就绪短路不重复下载）
- 位置：`src/app/src/test/java/com/obot/app/voice/AsrAssetProviderDownloadTest.kt:29-39` 只调用 `status()`/`ensureReady()`，从不调用 `downloadModel()`；生产短路分支 `src/app/src/main/java/com/obot/app/voice/offline_asr_engine.kt:107-111` 在测试中零覆盖（grep `downloadModel` 于 `src/app/src/test` 零命中）
- 问题：现有测试证明的是已下载文件在 `status`/`ensureReady` 下的就绪短路；若删去 `downloadModel` 的短路分支，本测试仍绿，provider 层重复下载只能靠设置页按钮禁用与真实下载成功路径兜底。核心下载/校验/取消链路本身经本地 socket 真实 HTTP 验证，非假绿。
- 建议：种子就绪文件后调用 `downloadModel()`，断言立即返回、`onProgress(100)` 且模型文件内容不变。

## 结论

- 改测方向复核：无迁就实现的改测。`tests/unit/test_verify_apk_flavors.py:173-177` 在既有保留断言之上新增「含模型即失败」负向断言，属 AC-0001 打包排除规格驱动；`tests/unit/test_asr_model_fetch.py` 的 `MODEL_DEST` 改径属模型改落 `modelsrc` 的规格驱动，exact-bytes 与校验拒绝断言均保留。危险模式扫描：新增测试无恒真断言、无删/反转 expect、无 `.skip`/`.only`、无注释断言、无 mock 被测类——socket 测试以真实本地 HTTP 服务喂字节触达真实下载器与真实 SHA 计算，provider 测试以真实 provider + 真实文件系统目录验证；既有 `skipif`（真实缓存例）非本轮新增。
- 本轮新发现：3 条（important 1、minor 2）
- 未进表的提示：无。复跑证据：过滤重跑 `AsrModelDownloaderTest`/`AsrAssetProviderDownloadTest`/`OfflineAsrEngineTest` 通过；clean 后无缓存全量重跑 `:app:testStandaloneDebugUnitTest` 与 `:testapp:testDebugUnitTest` 均 BUILD SUCCESSFUL；`pytest tests/unit/test_verify_apk_flavors.py tests/unit/test_asr_model_fetch.py -q` 为 14 passed, 1 skipped（既有真实缓存跳过例）。
- 总体判断：下载成功/校验/取消与 AC-0004 下载就绪证据可信、无假绿，但 AC-0002 后两分句无有效验证支撑打勾，阻断 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。pytest 重跑通过且门禁含模型不在包内负向断言；设备证据记 APK 50526616 字节、模型条目缺失、tokens 与 4 份 JNI 在包内。
- AC-0002：TICK-VOID，trust_prior。仅设备设置页文字支撑未下载状态一侧，真实 provider 的 `MODEL_NOT_DOWNLOADED` 引擎传播与 asset fallback 均无测试或设备记录，见 t0176_test_f0001。
- AC-0003：TICK-VALID，re_verified。本地 socket 四例真实触达下载器：成功落盘 SHA 一致、校验不符删 `.part`、404 与取消均删 `.part` 且错误码精确，已下载短路由真实 provider 测试覆盖 status/ensureReady 侧。
- AC-0004：TICK-VALID，trust_prior。证据记新装删 `files/asr` 后设置页未下载、下载至就绪、落盘 81828675 字节且设备侧 sha256sum 与常量一致、`.ready` 在位、强停重启仍就绪；收音后 `timed_out` 空转录如实记录归 t0175，符合本 AC 口径。
- AC-0005：TICK-VALID，re_verified。clean 后无缓存全量重跑两套 JVM 单测均 BUILD SUCCESSFUL，pytest 两文件 14 passed, 1 skipped。

coverage = 3/5

建议合并前人工抽查 trust_prior 项

verdict: FAIL

## Round 2 (2026-12-11T21:42:53+08:00)

reviewed_scope: 19efcbc6a5c0b60d

### 前轮 finding 复核

- `t0176_test_f0001`（important）：核心已消除，fallback 残留另记 `t0176_test_f0004`（minor）。`AsrAssetProviderDownloadTest.kt:32-44` 以真实 `ApkAsrAssetProvider` + 真实私有目录验证空模型时 `status().ready==false` 且详情含「尚未下载」、`ensureReady()` 抛 `MODEL_NOT_DOWNLOADED`（触达 `offline_asr_engine.kt:61-73` 与 `:90-95`）；`:47-57` 以同一真实 provider 构造 `OfflineAsrEngine`，factory 为 `error("recognizer must not be created")` 的 lambda，断言 `Failure(MODEL_NOT_DOWNLOADED)`——若接线误走 factory 将得到 `LOAD_FAILED` 而非该错误码，非恒真、非 mock 被测 provider。本轮过滤重跑该类 4/4 通过（`tests=` 计数核对，非空跑）。残留：AC-0002 第三分句 asset fallback（`offline_asr_engine.kt:65` bundled 就绪判断、`:96` `copyAsset(MODEL_ASSET...)`）仍无测试触达，见 f0004；该分支在现行 standalone 包内不可达（MergeAssets 删除模型）、`copyAsset` 为存量未改逻辑，故不再按 important 阻断。
- `t0176_test_f0002`（minor）：已消除（套件层面）。`AsrModelDownloaderTest.kt:84` 新增 `zipWithNext` 单调断言；300000 字节 payload 经 64KiB 缓冲实际产出多个中间进度值，断言在本例非空跑。单看本例若只剩终值 `[100]` 则 `zipWithNext` 为空、断言空真，但删除中途回调的回归会被取消例（`:144-160` 靠中途 `onProgress` 置位取消标志）与总时长例（`:124-141` 靠中途 `onProgress` 推进注入时钟）双双抓住，进度递增行为在套件层面成立。成功例再补「存在 \<100 中间值」属可选强化，见结论提示。
- `t0176_test_f0003`（minor）：已消除。`AsrAssetProviderDownloadTest.kt:60-69` 种子已就绪模型（3 字节 + tokens + marker）后真实调用 `downloadModel()`，断言 `progress.last()==100` 且模型大小仍 3；删除 `:107-111` 短路分支将触真实网络下载并覆盖文件（大小断言失败），删除 `onProgress(100)` 将使 `last()` 空表抛错，非假绿。本轮重跑通过。

### 本轮新发现

#### t0176_test_f0004 - AC-0002 asset fallback 分支仍无自动测试

- 严重度：minor
- 锚点：AC-0002 第三分句「已有包内资产的旧路径（asset fallback）仍可就绪」
- 位置：`src/app/src/main/java/com/obot/app/voice/offline_asr_engine.kt:65`、`:90-96`；`src/app/src/test/java/com/obot/app/voice/AsrAssetProviderDownloadTest.kt` 四例均未构造包内模型资产在位状态（`bundledAssetPresent` 为私有方法、无注入 seam）
- 问题：f0001 修复覆盖了未下载两分句与已下载短路，但 fallback 正向分支（包内资产在位 → `status ready=true`、拷贝落盘就绪）零测试；Round 1 建议中的「资产替身或等价注入」未实施。不定 blocking：现行 standalone 产物由 MergeAssets 强制删除模型、fallback 在发布包不可达，`copyAsset` 本体为 t0176 前存量逻辑未改动，回归面仅 `:65/:90` 两处新判断且误判后果是误报未下载后可经下载路径恢复（不静默）。
- 建议：给 `ApkAsrAssetProvider` 加 `bundledAssetPresent` 注入 seam（或 Robolectric 资产替身）补一例 fallback 就绪；不阻断本轮合并，可随后续 ASR 测试一并补。

### 专项抽查（本轮新增测试可信度）

- 下载器大小上限 `AsrModelDownloaderTest.kt:112-121`：本地服务声明 `Content-Length: 300000`、`expectedBytes=1000`，真实触达 `asr_model_downloader.kt:40-45` 写前拒绝分支并删 `.part`；删该检查则 SHA 本匹配将成功下载并触发 `fail()`，非假绿。
- 下载器总时长 `AsrModelDownloaderTest.kt:124-141`：注入时钟 + `onProgress` 每次推进 200ms 越过 100ms 上限，下一轮循环在 `asr_model_downloader.kt:56-58` 抛超时删 `.part`；时钟为生产入参 seam（默认值真实时钟），非 mock 被测类。删时长检查则下载成功触发 `fail()`。
- 结构门禁超限 `tests/unit/test_verify_apk_flavors.py:179-181`：61MiB 入参断言 `not ok` 且失败行含「体积」，对应 `scripts/verify_apk_flavors.py` 新增 ≤60MiB 检查；同例 `:170-171` 以恰 60MiB 正向通过，边界两侧均被钉住。删该检查则 `oversize.ok` 为真、本例失败。

## 结论

- 改测方向复核：无迁就实现的改测。本轮测试改动全为新增用例与加强断言（未下载两例、短路例、单调断言、声明超限/总时长两例、61MiB 超限断言），未见删断言、反转预期、就地改旧预期迁就实现。危险模式扫描：新增测试无恒真断言、无 `.skip`/`.only`、无注释断言、无 `@SuppressWarnings`；引擎传播例的 factory lambda 是系统边界替身且以「被调用即报错」钉住未调用语义，provider 与下载器均为真实实现 + 真实文件/本地 socket。
- 本轮新发现：1 条（minor 1：f0004）。前轮 f0001 核心消除、f0002/f0003 消除。
- 未进表的提示：可选覆盖扩展——成功例补「存在 \<100 中间进度值」断言（`AsrModelDownloaderTest.kt:77-85`）；流式超限分支（`asr_model_downloader.kt:62-67`，谎报小 `Content-Length` 而实际超限）与声明超限共用错误码，现仅后者被测。复跑证据：过滤重跑 `AsrAssetProviderDownloadTest`（4 tests）/`AsrModelDownloaderTest`（6 tests）/`OfflineAsrEngineTest`（10 tests）全过（XML 计数核对，skipped=0）；全量 `:app:testStandaloneDebugUnitTest` 重跑 843 tests 0 失败，`:testapp:testDebugUnitTest` UP-TO-DATE（输入未变）20 tests 0 失败；`pytest tests/unit/test_verify_apk_flavors.py -q` 7 passed, 1 skipped（既有真实产物跳过例）；独立查在盘 standalone debug APK 50526616 字节、无模型条目、tokens 与四份 JNI 在包内。
- 总体判断：AC-0002 未下载核心分支已由真实 provider 测试可信覆盖，下载/短路/门禁新增断言均为真实加强；仅 fallback 分支剩 minor 级测试缺口，不阻断 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。独立查在盘 standalone debug APK：50526616 字节 ≤60MiB、无 `model.int8.onnx` 条目、`tokens.txt` 与四份 JNI 在包内；pytest 含模型在包内与 61MiB 超限两条负向断言（`tests/unit/test_verify_apk_flavors.py:173-181`）重跑通过。
- AC-0002：TICK-VALID，re_verified。真实 provider 未下载 status/ensureReady 两例与引擎传播例重跑通过（`AsrAssetProviderDownloadTest.kt:32-57`，非恒真、factory 未被调用由报错 lambda 钉住）；asset fallback 分句由代码复验（`offline_asr_engine.kt:61-98` bundled 判断与存量 `copyAsset`），无自动测试记 f0004 minor。
- AC-0003：TICK-VALID，re_verified。下载器 6 例重跑全过：SHA 落盘一致、校验不符拒绝、404、声明超限写前拒绝、总时长超时、取消均删 `.part` 且错误码精确；`downloadModel()` 已就绪短路例与进度单调断言（套件层面由取消/超时例锁定中途回调）成立。
- AC-0004：TICK-VALID，trust_prior。依赖 `docs/tasks/t0176_asr_model_dynamic_download/evidence/device_verify.json`：新装删 `files/asr` 后设置页未下载、下载至就绪、落盘 81828675 字节且设备侧 sha256sum 与常量一致、`.ready` 在位、强停重启仍就绪；收音 `timed_out` 空转录如实归 t0175。
- AC-0005：TICK-VALID，re_verified。全量重跑 `:app:testStandaloneDebugUnitTest` 843 tests 0 失败；`:testapp:testDebugUnitTest` UP-TO-DATE 20 tests 0 失败；`pytest tests/unit/test_verify_apk_flavors.py -q` 7 passed, 1 skipped。

coverage = 4/5

verdict: PASS

## Round 3 (2026-12-11T21:49:07+08:00)

reviewed_scope: 7ced745d22c2acf7

### 前轮 finding 复核

- `t0176_test_f0004`（minor，处置表记撤回）：同意撤回，理由成立，独立核实三点。(1) 不可达性成立且强于处置表述：fetch 模型落点改 modelsrc（`scripts/fetch_asr_models.py` 的 `MODEL_DEST`），standalone Debug/Release 两条 MergeAssets 任务均删合并产物中的 `asr/model.int8.onnx`（`src/app/build.gradle.kts`），产物门禁再拦模型在包内；bridge 按结构门禁无 `assets/asr/`（`scripts/verify_apk_flavors.py`）。两变体包内都不可能有模型资产，正向分支（`src/app/src/main/java/com/obot/app/voice/offline_asr_engine.kt:90-98`，`bundledAssetPresent` 为真时 `copyAsset(MODEL_ASSET…)`）在任何现行交付构建中不可达，其否定方向（无资产 → `MODEL_NOT_DOWNLOADED`）已由未下载例真实覆盖。(2) `copyAsset` 未改属实：相对 diff_anchor 其函数体（`offline_asr_engine.kt:136-174`）无 hunk；同一函数经 tokens 补齐路径有真机落盘证据（`evidence/device_verify.json` 记 tokens.txt 75352 字节在位），非纯纸面存量。本 task 新增量仅 `bundledAssetPresent` 判断（`:58-59`、`:65`、`:90`），误判后果为误报未下载并引导下载，不静默吞错。(3) 既有安装 marker 短路已测：`AsrAssetProviderDownloadTest.kt:60-69`（downloadModel 短路）与 `:72-81`（status/ensureReady 短路）种子真实 model+tokens+marker 后断言一致，本轮重跑 4/4 通过。为不可达分支强造注入接缝只会测替身本身，不补测，撤回成立。
- `t0176_code_f0007`（minor，测试轴复核其对已测行为的影响）：已消除且无扰动。`src/app/src/main/java/com/obot/app/ui/AgentSettingsActivity.kt:900-901` onDestroy 首行 `asrDownloadCancelled.set(true)`：该字段为实例级 `AtomicBoolean`（`:134`）、点击下载时复位（`:266`）、`downloadModel` 的 `isCancelled` 读点（`:280`）；置位不可抛、无 return，不跳过其后 unregisterReceiver / boardScanner.stop() / ttsProbe.shutdown() / super.onDestroy()。取消语义下游（轮询 isCancelled → 删 `.part`）已由下载器取消例覆盖，本行只是多一个既有已测契约的触发点。独立复验：本轮过滤重跑 `AsrAssetProviderDownloadTest`（4 tests）/`AsrModelDownloaderTest`（6 tests）/`VoiceScopeSettingsUiTest`（3 tests）全过（XML 计数核对，skipped=0），编译链 BUILD SUCCESSFUL；随后全量重跑 `:app:testStandaloneDebugUnitTest` 843 tests 0 失败 0 跳过（含多个 Robolectric 构建 `AgentSettingsActivity` 并走销毁路径的既有用例），`:testapp:testDebugUnitTest` UP-TO-DATE（输入未变）。
- `t0176_test_f0001`/`f0002`/`f0003`：Round 2 已消除，本轮相关测试类重跑全过，无回归。

### 本轮新发现

无（0 条）。改测方向复核：无。本轮相对 Round 2 的交付变化仅 `AgentSettingsActivity` 一行与 progress 处置表，测试文件零改动，无删/反转断言、无迁就实现改测；无新增测试面（危险模式扫描沿用 Round 2 结论）。未进表的提示：fallback 正向分支在现行打包下已是死代码、AC-0002 该分句属真空表述——保留与否及 AC 订正属实现/spec 取舍，归 code 轴，不再以测试缺口记账。

## 结论

- 改测方向复核：无
- 本轮新发现：0 条
- 未进表的提示：fallback 死分支与 AC-0002 真空分句（见前轮复核 f0004 条），归 code 轴后续清理，本轴不阻断
- 总体判断：f0004 撤回理由经独立核实成立（双变体包内不可达 + copyAsset 未改且有 tokens 路径证据 + marker 短路已测），f0007 一行修复不扰动已测行为（全量 843 测重跑全过），无未解决 critical / important。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。本轮独立查在盘 standalone debug APK：50526616 字节 ≤60MiB、无 `assets/asr/model.int8.onnx` 条目、`tokens.txt` 与四份 sherpa/onnx JNI 在包内（既有构建产物，Round 2 后打包规则未变）。
- AC-0002：TICK-VALID，re_verified。真实 provider 未下载 status/ensureReady/引擎传播三例本轮随 `AsrAssetProviderDownloadTest` 重跑 4/4 通过；fallback 分句经代码复验为不可达分支且 `copyAsset` 未改、否定方向已测，与 f0004 撤回一致。
- AC-0003：TICK-VALID，re_verified。`AsrModelDownloaderTest` 本轮重跑 6/6 全过（SHA 落盘、校验拒绝、404、声明超限、总时长、取消），`downloadModel()` 短路例同批通过。
- AC-0004：TICK-VALID，trust_prior。依赖 `docs/tasks/t0176_asr_model_dynamic_download/evidence/device_verify.json` 的真机记录（新装删 files/asr 后未下载→下载就绪→SHA 一致→强停重启仍就绪，收音空转录归 t0175），本轮禁设备命令未复跑，口径同 Round 2。
- AC-0005：TICK-VALID，re_verified。本轮全量重跑 `:app:testStandaloneDebugUnitTest` 843 tests 0 失败 0 跳过（XML 计数）BUILD SUCCESSFUL；`:testapp:testDebugUnitTest` UP-TO-DATE（输入自 Round 2 全绿后未变）。

coverage = 4/5

verdict: PASS
