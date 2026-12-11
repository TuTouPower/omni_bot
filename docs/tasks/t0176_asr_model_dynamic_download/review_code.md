# Task review t0176（reviewer_focus: 代码）

- task：`t0176_asr_model_dynamic_download`
- spec：`docs/tasks/t0176_asr_model_dynamic_download/task.md`
- diff_anchor：`02451025df49f276be93136f0153aa4954dab20d`
- target：`git diff 02451025df49f276be93136f0153aa4954dab20d`
- round：1
- reviewed_at：2026-12-11T21:32:30+08:00

reviewed_scope: 5592b62844f372cd

## Findings

### t0176_code_f0001 - 模型排除未由 Gradle 强制，standaloneRelease 可静默带回模型

- 严重度：important
- 锚点：违反 spec 范围「standalone 变体打包排除 `assets/asr/model.int8.onnx`」；debug 侧 AC-0001 由后置门禁兜住，release 侧无门禁
- 位置：`src/app/build.gradle.kts:168-183`、`src/app/build.gradle.kts:262-272`、`scripts/fetch_asr_models.py:45`
- 问题：排除模型唯一机制是 fetch 脚本改写目标为 `modelsrc/`，Gradle 无 packaging/resources 排除，`verifyAsrAssets` 也只查 tokens 存在、不查模型缺席。存量 checkout 中 pre-t0176 的 `assets/asr/model.int8.onnx`（gitignore 文件，升级不自动清理）或从主仓软链的 assets 目录仍在时，模型照常进包：debug 被 `packageStandaloneDebug` 的 `finalizedBy(verifyStandaloneDebugArtifacts)` 拦下（构建失败而非静默），但 `packageStandaloneRelease` 只依赖 `verifyAsrAssets`、无任何后置结构门禁，release 可静默产出含 82MB 模型的约 132MB 包，本 task 核心目的落空。
- 建议：Gradle 层对 standalone 变体加 `assets/asr/model.int8.onnx` packaging 排除（与源目录状态无关）；至少同步注册 standaloneRelease 后置门禁并在 `verifyAsrAssets` 增加源目录模型缺席断言，残留文件时构建期明确失败并提示删除。

### t0176_code_f0002 - 下载流无大小上限与总时长上限，慢速/无限流可长期占锁写满存储

- 严重度：important
- 锚点：行为缺陷——重定向端持续供流时，app 私有存储被写满且单飞锁长期持有，后续 `ensureReady`/下载重试全部阻塞
- 位置：`src/app/src/main/java/com/obot/app/voice/asr_model_downloader.kt:36-52`、`src/app/src/main/java/com/obot/app/voice/offline_asr_engine.kt:102`、`src/app/src/main/java/com/obot/app/voice/offline_asr_engine.kt:181`
- 问题：流式写盘只以 EOF 后 SHA 判定成败，`contentLengthLong` 仅用于进度；无期望大小校验（`MODEL_BYTES` 常量已定义但全仓零引用），无超过期望字节即 abort 的逻辑；30s `readTimeout` 是单次读超时，端点以低于超时速率 trickle 供流时无总时长上限。SHA 锁定保证完整性不受影响，但可用性无界：无限流先写满磁盘才被拒绝，且整程持有 `LOCK`。固定 HTTPS URL 下触发概率低，但防线缺失与闲置常量同源。
- 建议：下载入参增加期望字节数，写入累计超限（或超过 `contentLength`）立即失败删 `.part`；另设总时长/总字节速率下限 deadline，超时取消。

### t0176_code_f0003 - 设置页未接取消信号，离开页面后下载不停且持续持锁

- 严重度：minor
- 锚点：spec 范围「下载器……失败清理与取消」在 UI 接线层落空（下载器本身支持取消）
- 位置：`src/app/src/main/java/com/obot/app/ui/AgentSettingsActivity.kt:267-276`、`src/app/src/main/java/com/obot/app/voice/offline_asr_engine.kt:36`、`src/app/src/main/java/com/obot/app/voice/asr_model_downloader.kt:43-45`
- 问题：设置页只传 `onProgress`，未传 `isCancelled`（默认恒 false）。activity 销毁使 `lifecycleScope` 取消，但阻塞式 IO 线程不会感知，下载继续跑满 82MB 并持有 `LOCK`，期间引擎 `ensureReady` 与新发起的下载全部排队等待。无数据损坏（applicationContext 无泄漏、进度更新随 scope 取消失效），仅资源浪费与等待时序不可控。
- 建议：以 Job 句柄或 AtomicBoolean 绑定 scope 生命周期给 `isCancelled` 供值（scope 取消/页面关闭即 true），下载循环在下一次读前退出并清理 `.part`。

### t0176_code_f0004 - rename 失败路径遗留 .part，且先删后 rename 与「原子重命名」注释不符

- 严重度：minor
- 锚点：spec 范围「`.part` 临时文件原子重命名、失败清理」；行为缺陷（清理契约缺口）
- 位置：`src/app/src/main/java/com/obot/app/voice/offline_asr_engine.kt:117-124`、`src/app/src/main/java/com/obot/app/voice/asr_model_downloader.kt:9`
- 问题：`model.delete()` 后 `part.renameTo(model)` 失败时直接抛错、不删 `.part`，与下载器注释及失败清理口径不符（下一轮下载靠 `outputStream` 截断才覆盖）。同目录 rename 失败概率低，且待替换的旧模型此时无 marker 本就不被信任，影响有限；但「先删后改名」留有正式模型缺席窗口，非注释宣称的原子替换。
- 建议：rename 失败分支补 `part.delete()`；如需真正原子替换，同目录用 `Files.move(ATOMIC_MOVE)` 并删除预删逻辑。

### t0176_code_f0005 - standalone 门禁未落地 AC-0001 的 ≤60MB 上限

- 严重度：minor
- 锚点：AC-0001「APK 文件 ≤60MB」无 durable 门禁，仅靠本次证据实测值
- 位置：`scripts/verify_apk_flavors.py:207`
- 问题：本 task 已改写 `evaluate_standalone` 并新增模型缺席断言，精确条目检查正确（49-51、184-188 行，大文件在 `read_entries` 中保留键名，判定成立）；但体积仍只查「为正」。模型换名打包或其它资产膨胀时门禁照样 PASS。属既有弱检查沿用，非本次引入的错误判定。
- 建议：standalone 增加 `apk_size <= 60 * 1024 * 1024` 断言，与 AC-0001 口径一致。

### t0176_code_f0006 - fetch 脚本注释与新落点矛盾

- 严重度：minor
- 锚点：「文档与实现不一致」（diff 相关）
- 位置：`scripts/fetch_asr_models.py:5-6`、`scripts/fetch_asr_models.py:45`
- 问题：新增注释称「Python 脚本仍备齐到 assets 仅作开发回退」，实际模型已改落 `modelsrc/`、仅 tokens 进 assets。后续维护者按注释操作会把模型放回错误目录（再叠加 f0001 无 Gradle 排除即进包）。
- 建议：注释改述为模型落 `modelsrc/` 作 Release 上传源、tokens 落 assets 随包。

## 结论

- 本轮新发现：6 条（important 2，minor 4）
- 未进表的提示：文件过大——`src/app/src/main/java/com/obot/app/voice/offline_asr_engine.kt` 406 行（达 400 行提示阈，本 task 净增），`src/app/src/main/java/com/obot/app/ui/AgentSettingsActivity.kt` 2144 行（存量大文件，本 task 净增 44 行），按规则仅提示不建 finding；手算圈复杂度无函数达 10（`downloadToPart` 约 8）。`status()` 每次调用经 `modelDir()` 做 `mkdirs` 且在设置页主线程调用，属查询副作用与主线程 IO 的轻微瑕疵，未达单列标准。已核实无问题：既有安装升级路径（filesDir 模型+marker 已存在时 `status`/`ensureReady`/`downloadModel` 短路成立、不重下载）；companion `LOCK` 跨 provider 实例单飞成立；进度回调经 `lifecycleScope.launch` 回主线程更新控件、线程安全成立；bridge 清单 `tools:node="remove"` 移除设置页，新 UI 不可达、无 bridge 行为变化；下载器重定向跟随、15s/30s 超时、流式 SHA 校验与异常删 `.part` 均成立。
- 总体判断：核心下载与就绪链路正确，但模型排除未在 Gradle/release 侧闭环、下载无大小与总时长上限，important 未清零前不可放行。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。独立查在案 standalone debug APK：50526616 字节，无 `model.int8.onnx` 条目，`tokens.txt` 与四份 JNI 在包内。
- AC-0002：TICK-VALID，re_verified。代码核对：`status` 未就绪详情、`ensureReady` 的 `MODEL_NOT_DOWNLOADED`、引擎映射 `Failure`、包内资产回退拷贝路径均成立。
- AC-0003：TICK-VALID，re_verified。核对下载器与短路实现及对应单测断言：SHA 落盘、校验失败删 `.part` 与正式文件、已就绪短路、进度递增到 100。
- AC-0004：TICK-VALID，trust_prior。依赖 `docs/tasks/t0176_asr_model_dynamic_download/evidence/device_verify.json` 的真机下载、设备侧 SHA、重启仍就绪与空转录归 t0175 记录，未执行设备命令独立复验。
- AC-0005：TICK-VALID，trust_prior。diff 核对 `evaluate_bridge` 未改且脚本断言适配，套件全绿依赖实施证据自述（本轮只读约束未重跑 Gradle/pytest）。

coverage = 3 / 5
建议合并前人工抽查 trust_prior 项

verdict: FAIL

## Round 2 (2026-12-11T21:39:21+08:00)

reviewed_scope: 19efcbc6a5c0b60d

## Findings

### t0176_code_f0007 - Activity 销毁路径未置位取消，旋转重建时下载续跑并持 LOCK

- 严重度：minor
- 锚点：行为缺陷——设置页销毁重建（旋转等）时 `asrDownloadCancelled` 保持 false，阻塞式下载继续占用 IO 线程与 provider `LOCK`，最长至总时长上限；新实例再次点击下载在 `LOCK` 上排队。无数据损坏（`.part` 清理与大小/时长上限均在位），仅时序与资源占用问题
- 位置：`src/app/src/main/java/com/obot/app/ui/AgentSettingsActivity.kt:900`（`onDestroy` 未置位）、`src/app/src/main/java/com/obot/app/ui/AgentSettingsActivity.kt:134`（flag 定义）、`src/app/src/main/java/com/obot/app/ui/AgentSettingsActivity.kt:1786-1787`（唯一置位点 `closeWakeWordsSubpage`）
- 问题：页面离开路径已接线（返回按钮 `:349`、系统返回回调 `:359` 均走 `closeWakeWordsSubpage` 置位），但 `onDestroy`（`:900-909`）无置位。清单未声明 `configChanges`，旋转会销毁重建 Activity：旧实例的 `lifecycleScope` 取消对 `Dispatchers.IO` 阻塞线程无效，下载继续跑满（上限为 `asr_model_downloader.kt:99` 的 10 分钟与精确字节上限），期间引擎 `ensureReady` 与新点击的下载全部等待 `LOCK`。与 t0176_code_f0003 同族，属其页面离开路径修复未覆盖的剩余面。
- 建议：`onDestroy` 开头补 `asrDownloadCancelled.set(true)`，与 `closeWakeWordsSubpage` 共用同一置位语义即可。

## 结论

- 前轮 finding 复核：
    - t0176_code_f0001 已消除。Gradle 强制层在位：`mergeStandaloneDebugAssets`/`mergeStandaloneReleaseAssets` 的 `doLast` 按 `intermediates/assets/<variant>/<task>/asr/model.int8.onnx` 删除模型（`src/app/build.gradle.kts:285-296`），路径形态与在盘 `intermediates/assets/standaloneDebug/mergeStandaloneDebugAssets`、`standaloneRelease/mergeStandaloneReleaseAssets/asr` 目录一致；fetch 第一层落点 `standalone/modelsrc/asr/model.int8.onnx`（`scripts/fetch_asr_models.py:45`）；standaloneRelease 后置门禁已注册并挂 `packageStandaloneRelease` 的 `finalizedBy`（`src/app/build.gradle.kts:274-281`），门禁失败抛 `GradleException`（`:239-241`），模型缺席断言在 `scripts/verify_apk_flavors.py:184-188`。残留/软链模型在 debug 与 release 均使构建失败，不再静默进包。
    - t0176_code_f0002 已消除。期望大小硬上限双点生效：响应声明超限即拒（`src/app/src/main/java/com/obot/app/voice/asr_model_downloader.kt:40-45`）、累计写入超限即中止（`:62-67`）；总时长上限为循环顶部每轮检查（`:56-58`）加可注入时钟参数（`:20`，默认 `System.currentTimeMillis()`，上限 10 分钟见 `:99`），trickle 供流在下一轮迭代即被截断，另有 30 秒单次读超时（`:27,:98`）兜底；provider 以 `MODEL_BYTES` 精确值传入（`src/app/src/main/java/com/obot/app/voice/offline_asr_engine.kt:120`），`MODEL_BYTES` 不再闲置。
    - t0176_code_f0003 已消除（页面离开路径）。`AtomicBoolean` 字段（`src/app/src/main/java/com/obot/app/ui/AgentSettingsActivity.kt:134`）、点击时复位（`:266`）、以 lambda 接入 `isCancelled`（`:280`）、`closeWakeWordsSubpage` 置位（`:1787`）；子页离开的两个入口均走该函数（`:349`、`:359`）。Activity 销毁路径未置位为剩余面，另开 t0176_code_f0007（minor）。
    - t0176_code_f0004 已消除（`.part` 清理契约）。provider 替换路径两条失败分支均删 `.part` 后抛错：旧模型删除失败（`offline_asr_engine.kt:124-127`）、`renameTo` 失败（`:128-131`）。删除后改名的非原子窗口仅对无 marker 的不受信旧文件可达（可信模型在 `:107-111` 短路返回，永不进入替换），无可观测后果；下载器注释「原子重命名」口径残留见未进表提示。
    - t0176_code_f0005 已消除。`evaluate_standalone` 新增体积断言 `apk_size <= 60 * 1024 * 1024`（`scripts/verify_apk_flavors.py:189`），与 AC-0001 的 60MiB 口径一致，模型换名打包或资产膨胀会被门禁拦截。
    - t0176_code_f0006 已消除。模块 docstring 新增 t0176 落点说明（`scripts/fetch_asr_models.py:6`：模型备至 `modelsrc` 作 Release 上传源与本地备料、tokens 仍进 assets），与 `MODEL_DEST`（`:44-45`）及安装逻辑一致，不再误导维护者把模型放回 assets。
- 本轮新发现：1 条（minor 1：t0176_code_f0007）
- 未进表的提示：文件过大——`src/app/src/main/java/com/obot/app/voice/offline_asr_engine.kt` 414 行（达 400 行提示阈，本 task 净增，按规则仅提示）、`src/app/src/main/java/com/obot/app/ui/AgentSettingsActivity.kt` 2150 行（存量大文件，本轮净增约 50 行）；其余触及文件均未达阈值（`src/app/build.gradle.kts` 306 行、`asr_model_downloader.kt` 101 行、`scripts/verify_apk_flavors.py` 288 行）。圈复杂度——手算 `downloadToPart` CC≈13（≥10 提示阈、\<15），分支线性可读，未见复杂度产出缺陷，仅提示。残留观察——下载器文档「留待调用方原子重命名」（`asr_model_downloader.kt:9`）与 provider 先删后改名实现口径不完全一致，无可观测后果；`src/app/build.gradle.kts:44-48` 与 `:140` 新增纯空白行属无行为 diff 噪声；`scripts/verify_apk_flavors.py:208` 旧「APK 体积为正」断言与新 ≤60MiB 断言并存，无害冗余。
- 总体判断：Round 1 两条 important（模型排除闭环、下载大小与时长上限）均已在实现层真实消除，六条前轮 finding 中五条完全消除、f0003 页面离开路径消除仅剩销毁路径 minor 残留（f0007），无未解决 critical / important，本轮 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。模型缺席与 ≤60MiB 断言（`scripts/verify_apk_flavors.py:184-189`）经 debug/release 两道后置门禁强制（`src/app/build.gradle.kts:270-281`，失败抛 `GradleException` 见 `:239-241`），MergeAssets 删除层（`:285-296`）与 fetch `modelsrc` 落点（`scripts/fetch_asr_models.py:45`）在位，tokens 与四份 JNI 保留断言未改（`scripts/verify_apk_flavors.py:182-191`）。
- AC-0002：TICK-VALID，re_verified。`status` 未就绪详情、`ensureReady` 的未下载错误与包内资产回退逻辑未被本轮修复改动语义；provider 替换失败路径均删 `.part`（`src/app/src/main/java/com/obot/app/voice/offline_asr_engine.kt:124-131`），无新增静默空转录路径。
- AC-0003：TICK-VALID，re_verified。下载器 SHA 流式校验（`src/app/src/main/java/com/obot/app/voice/asr_model_downloader.kt:68-80`）、精确大小上限（`:40-45,:62-67`）、总时长上限与可注入时钟（`:20,:56-58,:99`）、已就绪短路（`offline_asr_engine.kt:107-111`）、进度递增回调（`asr_model_downloader.kt:70`）均在实现层真实支撑该 AC。
- AC-0004：TICK-VALID，trust_prior。依赖 `docs/tasks/t0176_asr_model_dynamic_download/evidence/device_verify.json` 的真机下载、设备侧 SHA、重启仍就绪与空转录归 t0175 记录，本轮按只读约束未执行设备命令独立复验。
- AC-0005：TICK-VALID，trust_prior。diff 核对 `evaluate_bridge` 未改、bridge 门禁注册未动（`src/app/build.gradle.kts:298-306`），Gradle 与 pytest 套件全绿依赖实施侧证据，本轮未重跑构建与测试。

coverage = 3 / 5
建议合并前人工抽查 trust_prior 项

verdict: PASS

## Round 3 (2026-12-11T21:46:49+08:00)

reviewed_scope: 7ced745d22c2acf7

## Findings

无新发现。本轮为确认轮：仅复核 t0176_code_f0007 修复与 Round 2 处置行（`docs/tasks/t0176_asr_model_dynamic_download/progress.md:60-61`），扫描该 1 行修复是否引入新问题，未见回归。

## 结论

- 前轮 finding 复核：
    - t0176_code_f0007 已消除。`onDestroy` 入口第一行即 `asrDownloadCancelled.set(true)`（`src/app/src/main/java/com/obot/app/ui/AgentSettingsActivity.kt:900-901`），先于接收者注销、`boardScanner.stop()` 等既有拆除（`:902-909`），仅置位 AtomicBoolean、无视图/生命周期副作用。旋转路径成立：清单该 Activity 未声明 `configChanges`（`src/app/src/main/AndroidManifest.xml:86-88`），旋转必销毁重建；旧实例标志随旧实例置 true，下载循环每轮迭代检查取消（`src/app/src/main/java/com/obot/app/voice/asr_model_downloader.kt:53-55`，64KiB 分块边界，最坏滞后一次在途读、受 30 秒单次读超时约束 `:27`），命中即抛 `CANCELLED` 并删 `.part`（`:82-84`）、释放 provider 单飞锁。无双置/粘滞问题：标志为实例字段（`AgentSettingsActivity.kt:134`，每次构造新建 `AtomicBoolean(false)`），旧实例置 true 不污染重建后的新实例；与 `closeWakeWordsSubpage` 的置位（`:1788`）同为幂等 `set(true)`，再次点击下载时先复位 false（`:266`）后以 `:280` lambda 读回，复用路径无残留取消态。处置表「已修」一行（`progress.md:60`）与 diff 一致。
    - t0176_test_f0004 撤回（`progress.md:61`）：代码轴 sanity 通过，同意撤回。理由三点经核实成立：（1）fallback 在出厂构建不可达——standalone 经 fetch `modelsrc` 落点（`scripts/fetch_asr_models.py:45` 的 `MODEL_DEST`，仅 tokens 进 assets）、MergeAssets 后置删除（`src/app/build.gradle.kts:285-296`）、产物门禁模型缺席断言（`scripts/verify_apk_flavors.py:184-188`，R2 已核）三层排除，bridge 变体本身无 `assets/asr/`（`scripts/verify_apk_flavors.py:5`、`:143-148`），故 `bundledAssetPresent(MODEL_FILE)`（`src/app/src/main/java/com/obot/app/voice/offline_asr_engine.kt:58-59`）在任何出厂变体内恒 false，`:65` 的 bundled 就绪判断与 `:90-96` 的拷贝分支不可达；（2）`copyAsset` 为存量未改逻辑（`offline_asr_engine.kt:136-174`，对 anchor 的 diff 中该函数体仅作上下文、无增删行）；（3）既有安装的 marker 短路已有真实测试（`src/app/src/test/java/com/obot/app/voice/AsrAssetProviderDownloadTest.kt:60-81` 两例）。与 test reviewer Round 2 对该条的自身定级一致（minor、非阻断，误判后果仅误报未下载、可经下载恢复、不静默，`docs/tasks/t0176_asr_model_dynamic_download/review_test.md:66-78`）。注：AC-0002 fallback 分句的代码仍在位（`offline_asr_engine.kt:65`、`:90-98`），撤回仅涉测试接缝取舍，不影响代码轴勾选。
- 本轮新发现：0 条
- 未进表的提示：无。本轮确认范围外内容维持 Round 2 结论（指纹差异即上述 1 行修复与处置行，未发现修复引入的新行为面）。
- 总体判断：t0176_code_f0007 真修、t0176_test_f0004 撤回理由成立、1 行修复无副作用，无未解决 critical / important，本轮 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。依赖 Round 2 独立查在案 APK（50526616 字节、无模型条目、tokens 与四份 JNI 在包内）与模型排除/门禁代码核验（`src/app/build.gradle.kts:285-296`、`scripts/verify_apk_flavors.py:184-189`），本轮 1 行修复未触及打包面、未重跑构建。
- AC-0002：TICK-VALID，re_verified。本轮重读 provider 实现核对未下载详情（`offline_asr_engine.kt:71`）、`MODEL_NOT_DOWNLOADED` 抛出（`:90-94`）与 asset fallback（`:65`、`:90-98`）均在位且未被 1 行修复改动语义。
- AC-0003：TICK-VALID，re_verified。本轮重读下载器核对流式 SHA（`asr_model_downloader.kt:46-81`）、大小与时长上限（`:40-45`、`:56-67`）、取消检查（`:53-55`）与 provider 已就绪短路（`offline_asr_engine.kt:107-111`）均真实在位。
- AC-0004：TICK-VALID，trust_prior。依赖 Round 2 已采信的 `docs/tasks/t0176_asr_model_dynamic_download/evidence/device_verify.json` 真机下载/落盘 SHA/重启就绪记录，本轮按只读约束未执行设备命令。
- AC-0005：TICK-VALID，trust_prior。Round 2 已重跑 `:app:testStandaloneDebugUnitTest`（843 tests）与 `:testapp:testDebugUnitTest` 全绿及 bridge 门禁核验，本轮未重跑，1 行 UI 修复不触及 bridge 结构面。

coverage = 2 / 5
建议合并前人工抽查 trust_prior 项

verdict: PASS
