# Task review t0119（reviewer_focus: 代码）

- task：`t0119_embedded_offline_paraformer_asr`
- spec：`docs/tasks/t0119_embedded_offline_paraformer_asr/task.md`
- diff_anchor：`52b1f05a0650be51c9dfa469e2b38926a6e10817`
- target：`git diff 52b1f05a0650be51c9dfa469e2b38926a6e10817`
- round：1
- reviewed_at：2026-12-09T02:15:00+08:00

reviewed_scope: 842ada3e6c68daad

## Findings

### t0119_code_f0001 - 未拉取模型资产时 `:app:testDebugUnitTest` 直接失败

- 严重度：important
- 锚点：AC-0004「未拉取模型资产时 `:app` JVM 离线单测门禁仍可全部通过」
- 位置：`src/app/build.gradle.kts:86`（`tasks.matching { mergeDebugAssets / mergeReleaseAssets }`）、`src/app/build.gradle.kts:44-45`（`unitTests.isIncludeAndroidResources = true`）
- 问题：`includeAndroidResources = true` 使 `:app:testDebugUnitTest` 依赖 `mergeDebugAssets`，而 `verifyAsrAssets` 被挂到 `mergeDebugAssets` 上并在缺资产时抛 `GradleException`。已复现：`./gradlew :app:testDebugUnitTest --dry-run` 的任务图包含 `:app:verifyAsrAssets`；在去除 `src/main/assets/asr/` 的临时副本上执行同一命令，构建在 `:app:verifyAsrAssets` 处以「缺少内置离线语音模型资产…请先运行 python3 scripts/fetch_asr_models.py」失败（BUILD FAILED），一个单测都未运行。`docs/blueprint/testing.md:13` 的「未拉取模型时 JVM 单测仍可运行」同样不成立。
- 建议：把缺包校验挂到打包任务（`packageDebug` / `packageRelease` 或 `assemble*`）而不是 `merge*Assets`；或区分「仅单测」上下文不执行该校验。同步修正 `docs/blueprint/testing.md`。

### t0119_code_f0002 - 预热后无转写的路径永不调度空闲释放

- 严重度：important
- 锚点：AC-0002「连续空闲超过释放阈值…主动释放原生识别器资源」
- 位置：`src/app/src/main/java/com/aiou/agent/voice/offline_asr_engine.kt:194-204`、`:207-221`、`:235`、`:272-290`
- 问题：`scheduleIdleRelease()` 只在 `transcribe()` 的 `finally`（`:235`）调用。`preloadAsync()` 收到 `FLAG_START` 就会加载 78 MB 模型，但自身不调度释放；`transcribe()` 在空 PCM（`:207`）、预热前已取消（`:208`）、预热后已取消（`:210`）、推理前已取消（`:221`）四处早退，全部绕过 `finally`。真实路径：唤醒词触发 `FLAG_START` 预热 → 用户不说话，`voice_dialog_coordinator.kt:284-296` 判定静音后直接 return，根本不调用 `transcribe`；或预热期间硬急停命中 `:210/:221`。两条路径都使原生识别器常驻且无任何释放定时器。生产侧 `StandaloneVoiceRuntime.shutdown()` 只被测试辅助调用（`standalone_agent_host.kt:947`、`:968`），因此释放实际只依赖下一次成功转写，正是 spec 风险段所说「原生堆内存长期驻留」。
- 建议：预热成功后立即调度一次空闲释放（新一轮预热/推理时使旧 timer 失效）；或在所有早退分支统一走空闲调度；`shutdown()` 之外的待命关闭路径也应调用 `release()`。

### t0119_code_f0003 - 构建缺包校验不覆盖 jniLibs，可产出无原生库的 APK

- 严重度：important
- 锚点：AC-0004「实际打包 APK 缺少必需模型资产时在构建期给出明确缺包与拉取指引错误而不产出残缺安装包」
- 位置：`src/app/build.gradle.kts:73-84`；`scripts/fetch_asr_models.py:95-125`、`:164-165`
- 问题：`verifyAsrAssets` 只检查 `src/main/assets/asr/{model.int8.onnx,tokens.txt}`，不检查 `src/main/jniLibs/arm64-v8a/*.so`。拉取脚本先 `install_model()` 再 `install_android_libs()`，后者失败（归档缺成员、磁盘/权限错误）时模型资产已落盘、原生库缺失，脚本退出码 1 但仓库处于半完成态；此后 `assembleDebug` 通过校验并产出可安装的 APK，首次语音时才在 `com/k2fsa/sherpa/onnx/OfflineRecognizer.kt:260` 的 `System.loadLibrary` 抛 `UnsatisfiedLinkError`（被引擎兜底为 `LOAD_FAILED`）。同时 `ApkAsrAssetProvider.status()`（`offline_asr_engine.kt:45-56`）只看 APK assets 清单，体检仍显示「内置离线语音模型已就绪」，问题被掩盖到使用期。
- 建议：把 `jniLibs/arm64-v8a` 的 SO 清单（与脚本 `ANDROID_SO_FILES` 一致）纳入 `verifyAsrAssets`；体检至少覆盖原生库存在性。

### t0119_code_f0004 - 预热等待不响应取消，硬急停最多被阻塞 30 秒

- 严重度：minor
- 锚点：AC-0002「在途预热…收到硬急停/取消信号时立即中止当前转写流程」
- 位置：`src/app/src/main/java/com/aiou/agent/voice/offline_asr_engine.kt:250-255`、`:303`
- 问题：`awaitPreload()` 用 `pending.get(30, SECONDS)` 阻塞等待，期间不检查 `stop`。冷加载期间命中硬急停时，转写流程要等预热结束才在 `:210` 返回 `CANCELLED`；`VoiceDialogCoordinator` 的 ASR 用共享单线程执行器（`voice_dialog_coordinator.kt:445-447`），紧随其后的新语音会被排队拖慢。取消语义只在预热结束后生效，不是「立即中止」。
- 建议：以短超时轮询（如 `while (!done && !stop) get(50, MILLISECONDS)`）等待预热，命中停止即返回 `CANCELLED`。

### t0119_code_f0005 - 空闲释放与推理不互斥，存在原生句柄释放竞态

- 严重度：minor
- 锚点：行为缺陷（`recognize` 与 `release` 并发导致原生崩溃）
- 位置：`src/app/src/main/java/com/aiou/agent/voice/offline_asr_engine.kt:222`、`:234`、`:278-285`、`:292-299`、`:243-248`
- 问题：`inFlight` 在 `lock` 外写（`:222`/`:234`），空闲释放任务在 `lock` 内读（`:279`）；且 `shouldRelease` 判定（`:278-281`）与 `releaseHandle()`（`:292-299`）不是原子动作。空闲定时器落在「`ensureLoaded()` 返回后、`inFlight = true` 前」这一窗口，或落在「判定通过后、摘除 handle 前」时，新一次 `recognize()` 会与 `recognizer.release()` 并发，原生层 use-after-free。`shutdown()`（`:243-248`）同样不等在途推理直接释放（当前仅测试辅助调用，生产不可达）。窗口很窄，故记 minor，但属原生崩溃类缺陷。
- 建议：`inFlight` 置位与 handle 检查放进同一 `lock`；空闲释放先在锁内原子摘除 handle 并标记，再在锁外调用 `release()`；`shutdown()` 等待或推迟在途推理结束。

### t0119_code_f0006 - blueprint 仍把云端 ASR 当现状

- 严重度：minor
- 锚点：文档与实现不一致
- 位置：`docs/blueprint/domain.md:14`、`:16`、`:50`；`docs/blueprint/architecture.md:62`
- 问题：`domain.md` 仍写「16kHz/16-bit PCM → WAV → 外部 ASR 转写」「ASR 接口：OpenAI 兼容 `POST /v1/audio/transcriptions`，multipart 提交 WAV」「外部云服务仅 OpenAI 兼容 ASR」；`architecture.md:62` 仍写「模型与执行」支持「视觉+语音密钥双检与一键复用视觉接口/密钥」。这些行为已被本 diff 删除，作为长期真相的 blueprint 仍教读者使用不存在的配置与接口。
- 建议：同步改为直连 PCM 的内置离线 Paraformer 链路、仅多模态大模型配置。

## 结论

- 前轮 finding 复核：首轮，无。
- 本轮新发现：6 条（important 3，minor 3）。
- 未进表的提示：
    - 文件过大：`src/app/src/main/java/com/k2fsa/sherpa/onnx/OfflineRecognizer.kt` 1525 行，属 vendored sherpa-onnx v2.0.3 Kotlin API（与本地上游源码逐字节一致），按 vendor 排除；其余 diff 触及文件均未命中阈值（`AgentSettingsActivity.kt` 1295 行但本 task 净删，不适用）。
    - 圈复杂度：`OfflineAsrEngine.transcribe` ≈10（达到提示线），建议把空/取消早退、加载、推理拆成小函数；未达 ≥15，不进表。
    - 死代码：`OfflineAsrEngine.release()` 无生产调用（grep 零引用），`isLoaded()` 仅测试使用，可收敛为测试可见的内部入口。
    - 细微性能/DRY：`StandaloneVoiceRuntime.onBleAudioPacket`（`standalone_voice_runtime.kt:89-94`）对每个音频包 `parseAudioPacket` 一次（含 payload 复制，`ble_voice_gatt.kt:44`），协调器再解析一次；只读 `raw[3]` 或解析一次复用即可。
    - 测试钩子：`ReadinessCollector.offlineAsrStatusOverride`（`readiness_actions.kt:85-86`）是生产对象里的可变测试全局，与既有 test hook 风格一致，未单独出 finding。
    - Vendor 合规：5 个 `com.k2fsa.sherpa.onnx` 文件与上游一致，但未附 Apache-2.0 许可/来源说明，建议补 provenance 注释或 THIRD_PARTY 声明。
    - 已扫无命中：安全（固定 HTTPS + SHA-256 校验、tar 成员按 predicate 提取、无路径穿越；无新增密钥/敏感日志）、契约（`AsrError`/`AsrResult` 仍为 `internal`，无对外 API/配置键变更）、资源（无循环内 IO；体检的 assets 目录列举为轻量调用，主线程无重 IO）。
- 总体判断：离线替换与云端清理的主体实现完整，但 AC-0004 的「无模型资产仍可跑 JVM 单测」被构建接线破坏（已复现），AC-0002 的预热门径缺少空闲释放、取消不可中断，AC-0005 打勾证据不完整，本轮 FAIL。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`OfflineAsrEngine.transcribe` 直接消费 `capture.pcm16le`，`pcm16leToFloat` 归一化，空音频/空文本/资产异常分别返回 `EMPTY_AUDIO`/`EMPTY_TEXT`/`MISSING_ASSETS`/`ASSET_CHECKSUM`/`LOAD_FAILED`；`./src/gradlew :app:testDebugUnitTest --offline` 全绿（含 `OfflineAsrEngineTest` 5 项）。
- AC-0002：TICK-VOID，re_verified。构造期零加载、`FLAG_START` 预热、60 秒空闲释放均存在，但预热后无转写/静音/取消早退路径不调度释放（f0002），预热等待不响应取消（f0004），不满足 AC 语义。
- AC-0003：TICK-VALID，re_verified。生产源码与布局 grep 无 `asrBaseUrl/asrApiKey/asrModel/AsrClient/AsrConfig/WavEncoder/SECTION_ASR/etAsr*/btnCopyVlmToAsr` 残留（仅测试里保留旧快照 JSON 作为忽略键夹具）；`AgentState.encode` 与备份只序列化现有字段；体检改为 `AsrAssetStatus` 并渲染可诊断文案（`ReadinessCheckupTest` 覆盖缺失分支）。
- AC-0004：TICK-VOID，re_verified。缺资产时 `:app:testDebugUnitTest` 因 `verifyAsrAssets` 直接失败（已复现），且构建校验不覆盖 jniLibs（f0003）。
- AC-0005：TICK-VOID，trust_prior。实施记录只覆盖「打开设置」识别 + loaded/released 日志；AC 要求的「释放后再唤醒重载」「语音取消口令急停」「中英混合指令」均无真机证据（用户已同意不再补验取消口令）。

coverage = 2 / 5

verdict: FAIL

## Round 2 (2026-12-09T02:42:00+08:00)

reviewed_scope: ae8c19cf9328ab0a

### 前轮 finding 复核

- f0001 已消除：`verifyAsrAssets` 改挂 `packageDebug` / `packageRelease`（`src/app/build.gradle.kts:96-99`）。`./src/gradlew :app:testDebugUnitTest --dry-run` 任务图已不含 `verifyAsrAssets`；在去除 `src/main/assets/asr/` 与 `src/main/jniLibs/` 的副本上跑 `:app:testDebugUnitTest` 为 BUILD SUCCESSFUL，`assembleDebug` 图仍包含 `:app:verifyAsrAssets`。
- f0002 已消除：`preloadAsync` 成功回调调度空闲释放（`offline_asr_engine.kt:202-206`），新增 `preheat without transcribe releases after idle` 断言释放计数；`:app:testDebugUnitTest` 全绿。残留极窄路径（transcribe 自行 cold load 后早退）见结论提示，不再阻断。
- f0003 已消除：打包校验新增 `arm64-v8a` 四个 `.so`（`src/app/build.gradle.kts:75-92`）。缺资产副本上 `:app:verifyAsrAssets` 失败信息同时列出模型、tokens 与四个 JNI 库并附拉取指引。
- f0004 已消除：`awaitPreload(stop)` 以 50ms 轮询并在停止时立即返回（`offline_asr_engine.kt:254-261`），新增预热中硬急停测试断言 \<1.5s。
- f0005 修不彻底：`nativeLock` 已串行化 `recognize` 与原生 `release`（`offline_asr_engine.kt:229-231`、`:298-307`），但「取得 handle」与「标记 inFlight」仍不在同一临界区，残留窄窗口另记 f0008。
- f0006 已消除：`domain.md:14/16/50` 与 `architecture.md` 语音链路已改为内置离线识别；残留设置页文案与「内置离线语音说明」表述另记 f0007。

### t0119_code_f0007 - 设置页仍以「模型与语音密钥」命名仅含 VLM 的弹层

- 严重度：minor
- 锚点：AC-0003「设置页仅保留多模态视觉模型配置」——字段已删净，但可见文案仍指向语音密钥
- 位置：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:91`（`SettingsSheetKind.MODEL_KEYS("模型与语音密钥")`，`:978` 渲染为弹层标题）、`:855`（分组行 label）；`src/app/src/main/res/layout/include_settings_sheets.xml:296`（注释）；`docs/blueprint/architecture.md:62`
- 问题：`panelModelKeys` 只剩 `etVlmBase/etVlmKey/etVlmModel` 与执行上限字段，但弹层标题和设置行仍显示「模型与语音密钥」，用户会去找已不存在的语音密钥。`architecture.md:62` 同时声称该分组含「内置离线语音说明」，而布局中没有对应说明文案。
- 建议：标题/行文案改为「模型与执行」或「多模态模型密钥」，删除 `include_settings_sheets.xml:296` 的旧注释；architecture 要么补上离线语音说明，要么删掉该表述。

### t0119_code_f0008 - f0005 残留窗口：handle 获取与 inFlight 置位未原子化

- 严重度：minor
- 锚点：行为缺陷（f0005 修不彻底）——空闲释放可抢在 `ensureLoaded()` 返回与 `inFlight = true` 之间释放句柄，随后 `recognize` 访问已释放原生对象
- 位置：`src/app/src/main/java/com/aiou/agent/voice/offline_asr_engine.kt:216`、`:225-226`、`:229-231`、`:284-290`、`:298-307`
- 问题：交错顺序为：T 从 `ensureLoaded()` 拿到旧 handle H（未刷新 `lastUseAt`）→ 空闲任务在 `lock` 内读到 `!inFlight`、generation 与 elapsed 均通过 → `releaseHandle()` 摘除并 `H.release()` → T 置 `inFlight = true` 后进入 `nativeLock` 调 `H.recognize()`，此时原生对象已释放。`nativeLock` 只保证两个原生调用不重叠，无法阻止「先释放、后使用」。窗口仍在微秒级（需释放定时器恰好落在该窗口），故维持 minor。另 `ensureLoaded()`（`:263-276`）不检查 `shutdown`，`shutdown()`（`:247-252`）之后仍可发布新句柄且调度器已关闭，句柄无人释放（当前生产未调用 shutdown，影响限于测试路径）。
- 建议：在 `lock` 内一次性完成「确认 `handle === active` + `inFlight = true`」；空闲释放同样在 `lock` 内确认 `!inFlight` 后摘除，释放动作移到锁外；`ensureLoaded` 发布前检查 `shutdown`。

### t0119_code_f0009 - 空闲定时器可在收音中释放已预热模型，FLAG_END 重新冷加载

- 严重度：minor
- 锚点：AC-0002「收到语音流开始帧时在后台线程并行预热模型以掩盖冷加载耗时；整句收音结束后复用已就绪实例完成转写」
- 位置：`src/app/src/main/java/com/aiou/agent/voice/offline_asr_engine.kt:197-204`、`:278-296`
- 问题：`preloadAsync()` 在 `handle != null` 时直接 return，不刷新 `lastUseAt`、也不重排空闲定时器。场景：t=0 预热完成并排 60s 释放；t=55 用户再次 `FLAG_START`（模型仍在，`preloadAsync` 跳过）；t=60 定时器看到 `!inFlight` 且在途收音不参与判定，释放模型；t=62 `FLAG_END` 转写时 `ensureLoaded()` 冷加载，预热掩盖冷加载的收益丢失。属于 f0002 修复引入的边界回归，表现为偶发多 1s 级转写延迟。
- 建议：`preloadAsync()` 在 handle 已加载时也重排一次空闲释放（或刷新 `lastUseAt`）；或在 `FLAG_START`/`FLAG_END` 期间显式抑制释放。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。引擎直接消费 `capture.pcm16le`，空音频/空文本/资产异常分别返回结构化错误；`:app:testDebugUnitTest` 全绿（含 `OfflineAsrEngineTest`）。
- AC-0002：TICK-VALID，re_verified。预热成功即调度空闲释放（`offline_asr_engine.kt:202-206`），预热等待按 50ms 轮询取消（`:254-261`）；`preheat without transcribe releases after idle` 与预热中硬急停测试通过。f0009 为边界延迟残留，不影响 AC 语义成立。
- AC-0003：TICK-VALID，re_verified。云端 ASR 客户端/配置/控件/路由删除不变；体检仍以 `AsrAssetStatus` 展示缺失诊断；快照只序列化现有字段。f0007 为可见文案残留，不构成字段或行为回退。
- AC-0004：TICK-VALID，re_verified。无资产副本上 `:app:testDebugUnitTest` 通过、`:app:verifyAsrAssets` 失败并列出缺失模型与四个 `.so`；有资产时 `:app:testDebugUnitTest` 与 `:app:assembleDebug --offline` 均 BUILD SUCCESSFUL。
- AC-0005：TICK-VALID，trust_prior。依据实施侧证据（魅族 20 断移动数据安装最终 APK、外设麦克风「打开设置」识别成功、`offline paraformer model loaded` 与 60 秒 `released after idle` 日志）与用户 2026-12-09T02:00 明确豁免取消口令/中英混合/释放后重载子项，不再要求补验。

coverage = 4 / 5

未进表的提示：

- `src/app/src/main/java/com/k2fsa/sherpa/onnx/README.md` 是本轮新增的 provenance 说明（内容与 vendored v2.0.3 文件一致），但为未跟踪文件且未 `git add -N`，不在 `git diff` 输出中；提交前须纳入版本库。
- 残留极窄的释放缺口：`transcribe` 在无预热且 `ensureLoaded()` 成功后于 `:225` 早退时不会排空闲释放。生产必经 `FLAG_START` 预热，实际触发要求预热失败叠加冷加载中取消，建议后续在 `ensureLoaded` 成功后统一调度。
- `verifyAsrAssets` 与 `scripts/fetch_asr_models.py` 各维护一份四个 `.so` 清单，增删库时需同步；`OfflineAsrEngine.release()` 仍无调用方；`StandaloneVoiceRuntime.onBleAudioPacket` 仍对每个 BLE 包重复解析一次。
- 文件过大：仅 vendored `com/k2fsa/sherpa/onnx/OfflineRecognizer.kt`（1525 行，上游逐字节一致，按 vendor 排除）；其余 diff 触及文件未命中阈值。

总体判断：上轮 3 条 important 均以代码与本机门禁实测确认消除，AC 全部复核通过；本轮仅 3 条 minor（文案残留、极窄并发窗口、预热边界延迟），不阻断合并。

verdict: PASS

## Round 3 (2026-12-09T03:02:00+08:00)

reviewed_scope: 71a2134e572bf666

### 前轮 finding 复核

- f0007 已消除：设置弹层标题与分组行改为「模型与密钥」（`AgentSettingsActivity.kt:91`、`:855`），`architecture.md:62` 去掉了不存在的「内置离线语音说明」。仅 `include_settings_sheets.xml:296` 内部注释仍写「模型与语音密钥」，用户不可见，记提示。
- f0008 已消除主窗口：`transcribe` 把 `ensureLoaded()`、停止复查、`inFlight` 置位与 `recognize` 全部收进同一 `nativeLock`（`offline_asr_engine.kt:227-238`），`releaseHandle()` 同锁（`:309-318`），「先释放后使用」窗口关闭；`ensureLoaded()` 快路径已检查 `shutdown`（`:271-275`）。慢路径发布句柄前仍未复查 shutdown，残留窗口见 f0010。
- f0009 已消除：`preloadAsync()` 在 handle 已加载时刷新 `lastUseAt` 并重排空闲释放（`offline_asr_engine.kt:197-218`），旧代际定时器失效，收音中释放后重新冷加载的边界回归关闭。
- f0001~f0006 回归复核无回退：`verifyAsrAssets` 仍只挂 `packageDebug` / `packageRelease`（`build.gradle.kts:96-99`）；本轮在隔离副本上复跑：有资产时 `:app:testDebugUnitTest` 与 `:app:assembleDebug --offline` 均 BUILD SUCCESSFUL，去除资产/JNI 后 `:app:testDebugUnitTest` 仍通过、`:app:verifyAsrAssets` 按预期失败并列出全部缺失文件与拉取指引。

### t0119_code_f0010 - ensureLoaded 慢路径仍可在 shutdown 后发布句柄

- 严重度：minor
- 锚点：AC-0002「语音运行时关闭时主动释放原生识别器资源」；f0008 的 shutdown 子项修不彻底
- 位置：`src/app/src/main/java/com/aiou/agent/voice/offline_asr_engine.kt:271-287`、`:255-260`、`:206-209`、`:304-306`
- 问题：`shutdown()` 置位后 `releaseHandle()` 只清理当前句柄；若预热线程已进入 `ensureLoaded()` 慢路径并在 `factory.create` 中，`shutdown()` 不会等待其结束（`shutdownNow()` 不 await，JNI 创建也不响应中断），预热线程随后在 `:279-283` 无条件发布新句柄；此时 `releaseScheduler` 已关闭，`onSuccess { scheduleIdleRelease() }` 抛出的拒绝异常被 `runCatching` 吞掉并记日志，该原生句柄无人释放。若关闭后仍有 `transcribe`，`ensureLoaded()` 快路径先返回已发布句柄、再检查 `shutdown`（`:272-274`），关闭后仍会做一次推理。当前生产未调用 `StandaloneVoiceRuntime.shutdown()`（仅测试辅助 `standalone_agent_host.kt:947`、`:968`），影响限于测试与未来接入，故记 minor。
- 建议：`ensureLoaded()` 在 `synchronized(lock)` 发布前复查 `shutdown`，已关闭则 `created.release()` 并抛错；并把 `handle?.let { return it }` 放到 `check(!shutdown)` 之后，保证关闭后不再复用句柄。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。引擎直接消费 `capture.pcm16le`，空音频/空文本/资产异常返回结构化错误；隔离副本 `:app:testDebugUnitTest` 全绿（`OfflineAsrEngineTest` 9 项）。
- AC-0002：TICK-VALID，re_verified。预热成功即调度空闲释放、已加载时 `FLAG_START` 刷新 `lastUseAt` 并重排释放、`awaitPreload` 50ms 轮询取消；对应引擎用例全绿。f0010 为关闭期窄窗口，不影响正常运行路径。
- AC-0003：TICK-VALID，re_verified。云端 ASR 客户端/配置/控件/路由删除不变；设置弹层标题与分组行已改为「模型与密钥」，体检仍以 `AsrAssetStatus` 展示缺失诊断；快照只序列化现有字段。
- AC-0004：TICK-VALID，re_verified。隔离副本有资产时 `:app:testDebugUnitTest` + `:app:assembleDebug --offline` 成功；去除 `assets/asr` 与 `jniLibs` 后单测仍全绿、`verifyAsrAssets` 失败信息同时列出模型与四个 `.so` 并附拉取指引。
- AC-0005：TICK-VALID，trust_prior。依据实施侧证据（魅族 20 断移动数据安装最终 APK、外设麦克风「打开设置」识别成功、`offline paraformer model loaded` 与 60 秒 `released after idle` 日志）与用户 2026-12-09T02:00 明确豁免取消口令/中英混合/释放后重载子项，不再要求补验。

coverage = 4 / 5

未进表的提示：

- 环境观察：首次在共享 worktree 直接跑 `:app:testDebugUnitTest` 时与外部并发 Gradle 构建（`gradlew --status` 显示另一个 BUSY daemon）冲突，出现 60/65 `ClassNotFoundException` 与测试 XML 写入失败；在隔离副本复跑 BUILD SUCCESSFUL，判定为环境噪声，与提交内容无关。收尾门禁复跑前需确认无并发构建。
- `include_settings_sheets.xml:296` 注释仍写「模型与语音密钥」，建议顺手删除。
- `src/app/src/main/java/com/k2fsa/sherpa/onnx/README.md` 仍为未跟踪文件（未 `git add -N`），已直接读取评审其 provenance 内容；提交前须纳入版本库。
- `verifyAsrAssets` 与 `scripts/fetch_asr_models.py` 各维护一份四个 `.so` 清单；`OfflineAsrEngine.release()` 仍无调用方；`StandaloneVoiceRuntime.onBleAudioPacket` 仍逐包重复解析。均为既有提示，不影响本轮判定。
- 文件过大：仅 vendored `com/k2fsa/sherpa/onnx/OfflineRecognizer.kt`（1525 行，按 vendor 排除）；其余 diff 触及文件未命中阈值。

总体判断：f0007/f0009 已完全消除，f0008 的主竞态已消除（仅剩关闭期慢路径窄窗口，minor）；AC 全部复核通过，本轮 PASS。

verdict: PASS

## Round 4 (2026-12-09T03:14:00+08:00)

reviewed_scope: 36372bc88808f9ed

### 前轮 finding 复核

- f0010 已消除：`ensureLoaded()` 现在在 `lock` 内做发布判定，`shutdown` 已置位时不发布句柄，改为 `created.release()` 后抛 `IllegalStateException`（`offline_asr_engine.kt:279-293`）；新建句柄未发布即释放，不存在其它线程可达的窗口。新增 `shutdown during preload releases the created handle` 用例（`OfflineAsrEngineTest.kt:274`），在预热线程阻塞于 `factory.create` 时调用 `shutdown()`，断言释放计数为 1 且 `isLoaded()` 为 false，实测通过。
- f0001~f0009 回归复核无回退：`verifyAsrAssets` 仍只挂 `packageDebug` / `packageRelease`（`build.gradle.kts:96-99`）；`preloadAsync` 的已加载重排（`:197-218`）、`nativeLock` 包裹 `ensureLoaded`/`inFlight`/`recognize`（`:227-238`）、设置页与 blueprint 文案、云端 ASR 清理均与上轮一致，无新增改动。
- `review_code.md` 经 `md_format` 重排后结构保持可解析：`reviewed_scope`、`## Round N` 与 AC 复验小节均正常，本轮在此基础上追加。

### 本轮新发现

0 条。未发现新的 critical / important / minor。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。引擎直接消费 `capture.pcm16le`，空音频/空文本/资产异常返回结构化错误；隔离副本 `:app:testDebugUnitTest` 共 318 项全绿（`OfflineAsrEngineTest` 10 项）。
- AC-0002：TICK-VALID，re_verified。预热成功即调度空闲释放、已加载时 `FLAG_START` 刷新 `lastUseAt` 并重排释放、`awaitPreload` 50ms 轮询取消、关闭期慢路径丢弃并释放句柄；对应引擎用例全绿。
- AC-0003：TICK-VALID，re_verified。云端 ASR 客户端/配置/控件/路由删除不变；设置弹层标题与分组行为「模型与密钥」，体检以 `AsrAssetStatus` 展示缺失诊断；快照只序列化现有字段。
- AC-0004：TICK-VALID，re_verified。隔离副本有资产时 `:app:testDebugUnitTest` + `:app:assembleDebug --offline` BUILD SUCCESSFUL；去除 `assets/asr` 与 `jniLibs` 后单测仍全绿、`verifyAsrAssets` 失败信息同时列出模型与四个 `.so` 并附拉取指引。
- AC-0005：TICK-VALID，trust_prior。依据实施侧证据（魅族 20 断移动数据安装最终 APK、外设麦克风「打开设置」识别成功、`offline paraformer model loaded` 与 60 秒 `released after idle` 日志）与用户 2026-12-09T02:00 明确豁免取消口令/中英混合/释放后重载子项，不再要求补验。

coverage = 4 / 5

未进表的提示：

- 环境观察：共享 worktree 仍有外部 Gradle 构建占用 daemon，本轮门禁在隔离副本执行，避免上轮出现的测试结果互相覆盖；`gradlew --status` 显示外部 BUSY daemon 时不要在同目录复跑门禁。
- `include_settings_sheets.xml:296` 注释仍写「模型与语音密钥」，建议顺手删除。
- `src/app/src/main/java/com/k2fsa/sherpa/onnx/README.md` 仍为未跟踪文件（未 `git add -N`），已直接读取评审其 provenance 内容；提交前须纳入版本库。
- `verifyAsrAssets` 与 `scripts/fetch_asr_models.py` 各维护一份四个 `.so` 清单；`OfflineAsrEngine.release()` 仍无调用方；`StandaloneVoiceRuntime.onBleAudioPacket` 仍逐包重复解析。均为既有提示，不影响本轮判定。
- 文件过大：仅 vendored `com/k2fsa/sherpa/onnx/OfflineRecognizer.kt`（1525 行，按 vendor 排除）；其余 diff 触及文件未命中阈值。

总体判断：f0010 已按建议修复并有针对性用例覆盖，前轮全部 finding 消除，AC 全部复核通过，本轮 PASS。

verdict: PASS
