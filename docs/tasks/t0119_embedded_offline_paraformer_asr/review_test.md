# Task review t0119（reviewer_focus: 测试）

- task：`t0119_embedded_offline_paraformer_asr`
- spec：`docs/tasks/t0119_embedded_offline_paraformer_asr/task.md`
- diff_anchor：`52b1f05a0650be51c9dfa469e2b38926a6e10817`
- target：`git diff 52b1f05a0650be51c9dfa469e2b38926a6e10817`
- round：1
- reviewed_at：2026-12-09T02:16:51+08:00

reviewed_scope: 842ada3e6c68daad

## 验证记录

- `pytest tests/unit/test_asr_model_fetch.py -q`：4 passed（含本地缓存存在时的 `test_install_model_from_real_cache`）。
- `pytest tests/unit -q`：549 passed。
- `:app:testDebugUnitTest` 受影响用例：`OfflineAsrEngineTest` 5/5、`ReadinessCheckupTest` 8/8、`VoiceDialogCoordinatorTest` 13/13 通过；既有全量结果 XML 为 312 tests / 0 failures。
- 派审快照缺资产复现：临时移走 `src/app/src/main/assets/asr/` 后执行 `:app:testDebugUnitTest`，构建在 `:app:verifyAsrAssets` 处失败，错误为「缺少内置离线语音模型资产…请先运行 python3 scripts/fetch_asr_models.py」，一个单测都未运行；随后已还原资产。
- `:app:assembleDebug --offline`：成功；产物 129,576,891 bytes，`assets/asr/model.int8.onnx` 为 Stored，SHA-256 `3ef6c193…b229ec`，`tokens.txt` SHA-256 `4b2d964e…9897aa`，4 个 `arm64-v8a` JNI 库均为 Stored。
- 真机侧独立复核：设备安装包 `com.aiou.agent` versionCode 3（lastUpdateTime 2026-12-09 01:44:35），拉取的 base.apk 与本地重建 APK 大小一致，模型/tokens SHA 均匹配；logcat `01:56:50.725 AiOuOfflineAsr: offline paraformer model loaded`、`01:57:54.543 offline paraformer model released after idle`；`01:56:54` `com.aiou.agent` 启动 `com.android.settings/.Settings`，证明「打开设置」指令被执行。
- 审查期间工作区在 02:18 出现未纳入 `842ada` 的修改（`src/app/build.gradle.kts` 将缺包校验移到 `packageDebug/packageRelease`，`offline_asr_engine.kt` 增加预热成功后的空闲释放、`awaitPreload(stop)` 与 `nativeLock`）。本报告 findings 与 AC 判定按 `842ada` 派审快照给出；当前 worktree 指纹已不一致，需重新派审/重算，不能把漂移后的改动当作本轮已修。

## Findings

### t0119_test_f0001 - 派审快照缺模型资产时 `:app:testDebugUnitTest` 直接失败，AC-0004 打勾无门禁证据

- 严重度：important
- 锚点：AC-0004「未拉取模型资产时 `:app` JVM 离线单测门禁仍可全部通过」
- 位置：`src/app/build.gradle.kts:44-45`（`unitTests.isIncludeAndroidResources = true`）、`src/app/build.gradle.kts:86-88`（`mergeDebugAssets` / `mergeReleaseAssets` 依赖 `verifyAsrAssets`）；`docs/blueprint/testing.md:13`
- 问题：快照上 `verifyAsrAssets` 挂在 `mergeDebugAssets`，而 `includeAndroidResources` 使 `:app:testDebugUnitTest` 依赖 `mergeDebugAssets`；缺 `src/main/assets/asr/` 时 `verifyAsrAssets` 抛 `GradleException`，单测任务在启动前失败（已按上方步骤复现）。`docs/blueprint/testing.md:13`「未拉取模型时 JVM 单测仍可运行」与 AC-0004 第二句均不成立；本轮没有任何测试或门禁脚本覆盖「无模型资产仍跑单测」这一 AC 行为。漂移后的 `build.gradle.kts` 已把校验移到 `packageDebug/packageRelease`（本轮在无资产条件下复测 `OfflineAsrEngineTest` 可通过；全量单测未在无资产条件下重跑），但该修改不在 `842ada` 指纹内且没有回归测试，需下一轮重新验证。
- 建议：保留只在打包任务上校验的方案，并补一个可重复的构建/门禁测试（Gradle TestKit 或在 `test_cmd` 前置脚本中断言无资产时单测可执行）；同步修正 `docs/blueprint/testing.md`，撤回/重打 AC-0004 勾选须在新一轮完成。

### t0119_test_f0002 - 预热后无转写、静音或取消早退路径没有释放测试，快照上模型会常驻

- 严重度：important
- 锚点：AC-0002「连续空闲超过释放阈值或语音运行时关闭时主动释放原生识别器资源」
- 位置：`src/app/src/test/java/com/aiou/agent/voice/OfflineAsrEngineTest.kt:73-90`、`:132-155`、`FakeFactory.release` 在 `:52`；`src/app/src/main/java/com/aiou/agent/voice/offline_asr_engine.kt:194-204`、`:235`、`:272-290`；`src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:284-296`
- 问题：`scheduleIdleRelease()` 只在 `transcribe()` 的 `finally`（快照 `:235`）调用。`preloadAsync()` 收到 `FLAG_START` 就会加载模型，但自身不调度释放；空 PCM、预热前已取消、预热后已取消、推理前已取消四处早退都绕过 `finally`。真实路径：唤醒词触发 `FLAG_START` 预热 → 用户不说话，协调器判定静音后直接 return，根本不调用 `transcribe`；或预热期间硬急停命中取消早退。两条路径都让原生识别器常驻且无释放定时器。测试侧没有任何用例覆盖这些路径：`idle release` 用例只覆盖「成功 transcribe 后空闲」，且 `FakeFactory.release()` 是空实现，断言只检查 `isLoaded()` 内部布尔值，即使 `release()` 从未被调用也能通过；`shutdown()` 释放同样没有计数断言。漂移后的实现增加了 `preloadAsync().onSuccess { scheduleIdleRelease() }`，但仍没有对应测试。
- 建议：在 `FakeFactory` 增加 release 计数；补「预热后不转写」「预热中取消」「静音结束」三条空闲释放测试，以及 `shutdown()` 释放断言；实现侧在所有预热/取消早退路径统一调度释放或在预热成功时调度，并由测试锁定。

### t0119_test_f0003 - `FLAG_START` 预热接线与并行复用没有测试，现有预热用例是串行

- 严重度：important
- 锚点：AC-0002「收到语音流开始帧时在后台线程并行预热模型，整句收音结束后复用已就绪实例完成转写」
- 位置：`src/app/src/test/java/com/aiou/agent/voice/OfflineAsrEngineTest.kt:73-90`；`src/app/src/main/java/com/aiou/agent/voice/standalone_voice_runtime.kt:89-94`；`src/app/src/test/java/com/aiou/agent/voice/OfflineAsrEngineTest.kt:40-41`（`recognizeEntered` / `releaseGate` 未被任何用例使用）
- 问题：`lazy preheat loads once…` 先 `preloadAsync()`、等 `isLoaded()` 后再 `transcribe()`，是串行路径；从未让预热的 `Future` 处于 pending 时并发进入 `transcribe()`，因此 `awaitPreload()` 的等待/超时/取消分支没有被执行。`StandaloneVoiceRuntime.onBleAudioPacket` 的 `FLAG_START → preloadAsync()` 接线完全无测试；`StandaloneRuntimeWiringTest` 删除的 129 行运行时语音用例没有等价的离线预热替代。双重加载、预热阻塞调用线程、预热取消等回归都会以全绿通过。漂移后的 `awaitPreload(stop)` 与 `nativeLock` 也没有新增用例。
- 建议：给 `StandaloneVoiceRuntime` 注入可观测的测试引擎（或在 `OfflineAsrEngineTest` 用阻塞 `factory.create` 的 FakeFactory），发送真实 `FLAG_START` 包断言预热只提交一次；再并发调用 `transcribe()` 断言复用同一实例、取消在 preload 等待中及时返回。

### t0119_test_f0004 - AC-0001 的资产损坏、初始化失败、空文本分支无测试

- 严重度：minor
- 锚点：AC-0001「对空音频、近似无声帧或未识别出有效文字返回结构化空文本错误，对内置模型资产缺失、损坏或初始化失败返回可诊断错误且不崩溃」
- 位置：`src/app/src/test/java/com/aiou/agent/voice/OfflineAsrEngineTest.kt:92-114`；`src/app/src/main/java/com/aiou/agent/voice/offline_asr_engine.kt:213-232`；`src/app/src/main/java/com/aiou/agent/voice/offline_asr_engine.kt:45-100`（`ApkAsrAssetProvider`）
- 问题：现有用例只覆盖 `MISSING_ASSETS` 与 `EMPTY_AUDIO`；`ASSET_CHECKSUM`（损坏资产）、`LOAD_FAILED`（`factory.create` 抛异常、`recognize` 抛异常）与 `EMPTY_TEXT`（识别结果为空串）均无测试。`FakeFactory` 的 `result` 参数没有用在空文本用例，`recognizeEntered`/`releaseGate` 也未使用。`ApkAsrAssetProvider` 的 SHA-256 校验、`.part` 原子落盘与 `.ready` 标记没有任何直接测试，测试全部走 `FakeAssetProvider`，生产侧真正的「损坏/初始化失败」诊断未被触达。测试策略明确写了「资产缺失/校验失败时的可诊断错误」，校验失败分支目前无覆盖。
- 建议：补 `FakeFactory(result = "")` 的 `EMPTY_TEXT` 用例、`FakeFactory.create` 抛 `IllegalStateException` 的 `LOAD_FAILED` 用例、`AsrAssetException(ASSET_CHECKSUM)` 用例，并用 Robolectric 临时 assets 覆盖 `ApkAsrAssetProvider` 的缺失/校验失败/原子落盘。

### t0119_test_f0005 - 模型安装用例按本地缓存 skipif，JNI 库安装完全无测试

- 严重度：important
- 锚点：AC-0004「提供带完整性校验的模型拉取与打包构建链路」
- 位置：`tests/unit/test_asr_model_fetch.py:48-59`；`scripts/fetch_asr_models.py:95-125`
- 问题：`test_install_model_from_real_cache` 用 `@pytest.mark.skipif(not (ROOT / "local" / "sherpa" / ...).is_file())` 控制执行；干净 clone/CI 没有 `local/sherpa` 时该用例直接 skip，唯一覆盖 `install_model()` 归档成员提取与 SHA 校验的用例缺席。`install_android_libs()` 没有任何测试（本地缓存存在时也不执行），JNI 库成员选择、缺成员错误与落盘行为没有被门禁覆盖；漂移后的 `verifyAsrAssets` 虽补了 jniLibs 存在性检查，也没有测试。`skipif` 降低行为覆盖，属于危险模式扫描命中项，不能作为合法「有意不测」处理（上下文只声明不发起真实外部下载，未声明本地安装测试可跳过）。
- 建议：在 `tmp_path` 构造一个小型 `tar.bz2`（含 `model.int8.onnx`、`tokens.txt` 与 `jniLibs/arm64-v8a/*.so` 的替身），去掉 skipif，直接测 `install_model` 与 `install_android_libs` 的成功/缺成员/校验失败；真实 79 MB 缓存测试可保留为可选附加，不作为唯一覆盖。

### t0119_test_f0006 - 体检缺失分支只断言 `ready=false`，未验证诊断文案与状态灯

- 严重度：minor
- 锚点：AC-0003「运行体检直接核验内置离线语音模型资产就绪状态并在资产缺失或损坏时展示可诊断错误」
- 位置：`src/app/src/test/java/com/aiou/agent/ui/ReadinessCheckupTest.kt:353-374`；`src/app/src/test/java/com/aiou/agent/ui/wake_word_localization_test.kt:118-133`；`src/app/src/main/java/com/aiou/agent/ui/readiness_checkup.kt:465`；`src/app/src/main/java/com/aiou/agent/ui/chat_stream_renderer.kt:993`
- 问题：缺失资产用例传入 `AsrAssetStatus(false, "内置离线语音模型资产缺失：asr/model.int8.onnx")`，但只断言 `asr_and_wake.ready == false`，不断言 `reason` 包含该 detail、`ReadinessLightId.VOICE_WAKE_AND_TTS` 为未就绪、severity 为 ERROR；就绪分支也没有断言「内置离线语音模型已就绪」文案。`chat_stream_renderer` 的「离线语音模型未就绪」映射、设置页不再出现 ASR 输入控件、`AgentState`/口令备份不含旧 `asr_*` 字段均没有断言。测试策略明确要求「离线模型就绪体检项（就绪/缺失错误）文案与状态灯」，目前只验证了布尔状态；删除 `offlineAsrError` 或改错文案仍会全绿。
- 建议：断言 `reason` 包含传入的 detail、对应的 voice 灯为未就绪且 severity=ERROR；补就绪文案断言与设置页 ASR 控件缺失断言；在 `AgentState.encode()`/备份 JSON 上断言不含 `asr_base_url/asr_api_key/asr_model`。

### t0119_test_f0007 - AC-0005 真机证据未覆盖中英混合与释放后再次唤醒重载

- 严重度：important
- 锚点：AC-0005「说出中文及中英混合指令并准确转写……静置超过空闲释放窗口后观测到识别器释放日志，再次唤醒可正常重新加载并完成转写」
- 位置：`docs/tasks/t0119_embedded_offline_paraformer_asr/progress.md:33`（实施记录）；真机 logcat 关键行见「验证记录」
- 问题：已独立核验最终 APK 的 124 MB 体积、模型/tokens SHA、arm64 JNI 库，以及 `offline paraformer model loaded`、60 秒后 `released after idle`、`com.aiou.agent` 启动设置的日志，能证明「打开设置」中文指令与空闲释放；但没有中英混合指令的转写证据，也没有释放后第二次 `offline paraformer model loaded`/第二次转写的证据。用户只确认「不再补验取消口令」，不能据此把其余未覆盖子项视为已验证；AC-0005 的这三处（取消口令、混合指令、释放后重载）中两处仍无替代验证。取消口令由 `VoiceDialogCoordinatorTest` 的取消词用例间接覆盖，但真机子项已按用户意见豁免，本报告不要求补验。
- 建议：补一次释放后再次唤醒的 `logcat`（第二次 loaded + 完成指令）与一条中英混合指令；若用户接受仅以单测替代，按「用户确认」在 AC-0005 复验方式中写明豁免范围并撤回对应打勾，不可直接保留 `- [x]`。

## 结论

- 前轮 finding 复核：首轮，无。
- 改测方向复核：无「迁就实现」的改测。`AsrClientTest`、`WavEncoder` 测试与 HTTP ASR 断言删除属规格要求；`StandaloneRuntimeWiringTest` 删除的云端 ASR 运行时用例合法，mute 顺序由 `SpeechCoordinatorTest` 覆盖，取消后丢弃旧转写由 `VoiceDialogCoordinatorTest` 的 `cancelAll during blocking ASR discards stale transcript and never starts runGoal` 覆盖；但该删除没有补回运行时 `FLAG_START` 预热覆盖，见 f0003。
- 本轮新发现：7 条（important 5：f0001/f0002/f0003/f0005/f0007；minor 2：f0004/f0006）。
- 未进表的提示：
    - 审查范围漂移：02:18 后 `src/app/build.gradle.kts`、`src/app/src/main/java/com/aiou/agent/voice/offline_asr_engine.kt`、`docs/blueprint/domain.md` 出现未纳入 `842ada` 的修改；本报告按派审快照出具，当前指纹不一致，需重新派审/重算。
    - 可选覆盖扩展：设置页 ASR 控件缺失断言、`AgentState`/口令备份不含旧 `asr_*` 断言、`chat_stream_renderer` 文案断言、`ApkAsrAssetProvider` 真实资产校验测试、`install_android_libs` 测试、`OfflineAsrEngineTest` 的 `now` 可变变量跨线程可见性（建议 `AtomicLong`，当前测试有小概率 flake）。
    - 测试钩子：`ReadinessCollector.offlineAsrStatusOverride` 是生产对象里的可变测试全局；UI/体检测试统一 override 为 true，导致真实 `ApkAsrAssetProvider.status()` 的缺失/损坏路径没有被测试触达（与 f0006 相关）。
    - 真机证据：APK 与 logcat 已独立核验；无中英混合与释放后重载，见 f0007。
- 总体判断：云端 ASR 删除与离线主体链路已完成，但派审快照上 AC-0004 的「无资产单测门禁」可复现失败，AC-0002 的预热/取消释放路径缺测试且快照实现存在常驻风险，AC-0005 的混合指令与释放后重载无真机证据；存在未解决的 important，本轮 FAIL。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`OfflineAsrEngineTest` 5 项通过，PCM 归一化、空音频、缺失资产结构化失败与成功转写均覆盖；设备日志证明「打开设置」中文转写并执行。损坏资产、初始化失败与空文本分支见 f0004，属未覆盖扩展。
- AC-0002：TICK-VOID，re_verified。快照上预热后无转写/静音/取消早退不调度释放（f0002），且没有 `FLAG_START` 接线/并行预热/预热取消测试（f0003）；`idle release` 仅验证成功转写后的内部 `isLoaded` 状态。
- AC-0003：TICK-VALID，re_verified。全仓无 `asrBaseUrl/asrApiKey/asrModel/AsrClient/AsrConfig/WavEncoder/SECTION_ASR/etAsr*/btnCopyVlmToAsr` 残留；体检就绪/缺失状态测试存在。诊断文案/状态灯未断言见 f0006。
- AC-0004：TICK-VOID，re_verified。脚本 SHA/缓存/缺包测试 4 项通过，`assembleDebug --offline` 成功且 APK 含模型与 JNI；但派审快照缺资产时 `:app:testDebugUnitTest` 在 `:app:verifyAsrAssets` 失败（已复现），AC-0004 第二句不成立；`install_model` 还依赖本地缓存 skipif（f0005）。漂移后代码已改，需新轮重验。
- AC-0005：TICK-VOID，trust_prior。已核验最终 APK（模型 SHA、JNI 库）与 loaded/released/设置启动日志；中英混合指令与释放后再次唤醒重载无真机证据，取消口令按用户确认豁免；见 f0007。

coverage = 2 / 5

verdict: FAIL

## Round 2 (2026-12-09T02:43:16+08:00)

reviewed_scope: ae8c19cf9328ab0a

### 本轮复验

- `pytest tests/unit/test_asr_model_fetch.py -q`：7 passed（fake tar 安装、校验失败、JNI 安装）。
- `pytest tests/unit -q`：552 passed。
- 无模型资产条件（临时移走 `src/app/src/main/assets/asr/`）跑 `:app:testDebugUnitTest`：317 tests / 0 skipped / 0 failures，BUILD SUCCESSFUL；同条件 `:app:assembleDebug` 在 `:app:verifyAsrAssets` 失败，错误同时列出模型/JNI 缺失并附 `python3 scripts/fetch_asr_models.py` 指引。
- 恢复资产后 `:app:assembleDebug --offline` BUILD SUCCESSFUL，APK 129,576,891 bytes，`assets/asr/model.int8.onnx`、`tokens.txt` 与 4 个 `arm64-v8a` JNI 库均在包内。
- 受影响测试类：`OfflineAsrEngineTest` 9/9、`StandaloneRuntimeWiringTest` 14/14、`ReadinessCheckupTest` 8/8 通过。
- 设备侧复核：最终 APK 的模型/tokens SHA 与 arm64 JNI 库已核验；`AiOuOfflineAsr` 的 `offline paraformer model loaded`、60 秒后 `released after idle` 及 `com.aiou.agent` 启动设置的日志仍在；用户 02:00 豁免记录见 `docs/tasks/t0119_embedded_offline_paraformer_asr/progress.md`。

## Findings

### t0119_test_f0008 - `hard stop during preheat` 用例实际在预热前触发停止，未覆盖在途预热取消

- 严重度：important
- 锚点：AC-0002「在途预热或推理收到硬急停/取消信号时立即中止当前转写流程且不触发后续任务执行」
- 位置：`src/app/src/test/java/com/aiou/agent/voice/OfflineAsrEngineTest.kt:183-216`（`stop.trigger()` 在 `:204`，`engine.preloadAsync()` 在 `:207`，`transcribe()` 在 `:208`）；`src/app/src/main/java/com/aiou/agent/voice/offline_asr_engine.kt:222`（首个 stop 检查）、`:262-268`（`awaitPreload` 轮询）
- 问题：停止信号在 `preloadAsync()` 启动之前就已触发。`transcribe()` 在第一个 `stop?.isStopped()` 检查（`offline_asr_engine.kt:208`）直接返回 `CANCELLED`，从未进入 `awaitPreload(stop)` 的 50ms 轮询。该用例在旧版 `awaitPreload()` 无 stop 参数、阻塞等待 30 秒的实现上同样会通过（首个 stop 检查已短路），所以它没有验证 f0003 要求的「在途预热收到硬急停立即中止」；把 `awaitPreload(stop)` 改回 `pending.get(30s)` 或删除循环内 stop 检查，测试仍会全绿。`startedAt < 1_500ms` 只证明 pre-stopped 状态不等待，不能证明等待期间响应新信号。
- 建议：在 fake factory 中加 `preloadEntered` latch；先 `preloadAsync()`，等 factory 进入阻塞后再从另一线程 `stop.trigger()`，断言 `transcribe` 在 gate 释放前返回 `CANCELLED`；同时断言取消后不再 `recognize`、不触发 `runGoal`。相关实现行为可保持现状，但测试必须真正落在 `awaitPreload` 的等待窗口内。

## 结论

- 前轮 finding 复核：
    - f0001 已消除：无资产条件下 `:app:testDebugUnitTest` 317 项通过；同条件 `:app:assembleDebug` 在 `:app:verifyAsrAssets` 失败并给出拉取指引；有资产 `:app:assembleDebug --offline` 成功。
    - f0002 已消除：`preheat without transcribe releases after idle` 增加 `FakeFactory.releases` 计数断言，9 项引擎测试通过。
    - f0003 修不彻底：新增 FLAG_START 接线与重复预热测试，但 `hard stop during preheat` 用例实际是预热前 stop，未覆盖在途取消，见 f0008；AC-0002 的在途预热取消仍无有效证据。
    - f0004 已消除：`ASSET_CHECKSUM`、factory 初始化 `LOAD_FAILED`、`EMPTY_TEXT` 三个分支均有断言并通过；`ApkAsrAssetProvider` 直接校验测试仍属可选覆盖。
    - f0005 已消除：fake tar 覆盖 `install_model` / `install_android_libs` 与校验失败，7 项通过；真实缓存 `skipif` 用例保留为可选集成，fake tar 已覆盖同一生产逻辑，不构成覆盖缺口。
    - f0006 已消除：缺失分支断言 `VOICE_WAKE_AND_TTS` 灯、`reason` 文案与未就绪灯；通过。
    - f0007 按用户授权关闭：`progress.md` 02:00 记录用户明确豁免取消口令/中英混合/释放后重载；最终 APK、`loaded`/`released after idle` 与设置启动证据可核验，AC-0005 记 `trust_prior`，不再要求补验。
- 改测方向复核：无「迁就实现」的改测；`AsrClientTest`、`WavEncoder` 与 HTTP ASR 断言删除属规格要求；`ReadinessCheckupTest` 的缺失分支新增灯位/文案断言是增强，不是弱化。
- 本轮新发现：1 条（important f0008）。
- 未进表的提示：
    - 审查范围漂移：本报告按 `ae8c19cf9328ab0a` 快照出具；落盘时 `src/app/src/main/java/com/aiou/agent/voice/offline_asr_engine.kt` 与 `docs/blueprint/architecture.md` 的 mtime 为 02:43:54（`preloadAsync` 复用已加载模型时重排空闲释放、`ensureLoaded` 增加 shutdown 检查等），晚于本快照；`task.py review-status` 报 `review_scope=stale`，需重新派审后重判。
    - 可选覆盖扩展：`OfflineAsrEngineTest` 的 `var now` 由测试线程写入、调度线程读取，缺少同步（建议 `AtomicLong`，当前有小概率 flake）；`test_install_model_rejects_checksum_mismatch` 只覆盖 model 校验失败，tokens/JNI 缺成员失败未覆盖；`ApkAsrAssetProvider` 真实 SHA/原子落盘仍无直接测试；体检就绪分支文案、设置页 ASR 控件缺失、`AgentState` 快照不含旧 `asr_*` 字段仍只有编译期/间接覆盖。
    - `test_install_model_from_real_cache` 的 `skipif` 是可选真实缓存集成用例，fake tar 已覆盖同一生产逻辑，本轮不按危险模式出 finding。
    - `StandaloneRuntimeWiringTest` 新增用例只断言 `engine.isLoaded()`，未测量 `onBleAudioPacket` 是否非阻塞；后台并行预热的非阻塞性仍靠代码结构保证。
- 总体判断：前轮 f0001/f0002/f0004/f0005/f0006 已实际修复，f0007 按用户授权关闭；唯一未消除的是 f0003 的预热中硬急停覆盖——新增用例在预热启动前就触发 stop，无法验证 `awaitPreload(stop)` 的在途取消，故 AC-0002 仍不能判为有效覆盖，本轮 FAIL。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`OfflineAsrEngineTest` 9 项覆盖 PCM 归一化、空音频、缺失资产、校验失败、初始化失败、空文本与成功转写；设备日志证明「打开设置」中文转写并执行，静音帧由既有协调器测试拦截。
- AC-0002：TICK-VOID，re_verified。预热完成释放、重复预热复用、FLAG_START 接线与空闲重载均有测试；但 `hard stop during preheat` 实际在预热前触发 stop，未进入 `awaitPreload(stop)` 等待窗口（f0008），AC 的「在途预热收到急停立即中止」仍无有效验证。
- AC-0003：TICK-VALID，re_verified。全仓无 `asrBaseUrl/asrApiKey/asrModel/AsrClient/AsrConfig/WavEncoder/SECTION_ASR/etAsr*/btnCopyVlmToAsr` 残留；体检缺失分支断言 voice 灯与 `reason` 文案，就绪状态与全量单测通过。
- AC-0004：TICK-VALID，re_verified。无模型资产时 `:app:testDebugUnitTest` 317 项全通过、`:app:assembleDebug` 在 `:app:verifyAsrAssets` 失败并列出缺包与拉取指引；有资产时 `assembleDebug --offline` 成功，`pytest tests/unit/test_asr_model_fetch.py` 7 项通过。
- AC-0005：TICK-VALID，trust_prior。依据最终 APK（模型/tokens SHA、arm64 JNI）、离线「打开设置」、`offline paraformer model loaded` 与 60 秒 `released after idle` 日志，以及用户 2026-12-09T02:00 明确豁免取消口令/中英混合/释放后重载子项；不再要求补验。

coverage = 3 / 5

verdict: FAIL

## Round 3 (2026-12-09T02:53:02+08:00)

reviewed_scope: 71a2134e572bf666

### 本轮复验

- `OfflineAsrEngineTest` 9/9 通过，连续 3 次 `--rerun-tasks` 均 BUILD SUCCESSFUL、0 skipped / 0 failures。
- 复核 `hard stop during preheat cancels without waiting full preload window`（`src/app/src/test/java/com/aiou/agent/voice/OfflineAsrEngineTest.kt:183-224`）：先 `preloadAsync()`，在 caller 线程提交 `transcribe(..., stop)`，`Thread.sleep(100)` 后再由测试线程 `stop.trigger()`，`pending.get(2, SECONDS)`；旧版 `awaitPreload()` 无 stop 参数、阻塞等满 factory gate 的 2 秒时，`pending.get(2s)` 会超时失败，当前实现约 150ms 返回 `CANCELLED`，不再复现 Round 2 的预热前触发假绿。
- 无模型资产条件（临时移走 `src/app/src/main/assets/asr/`）`--rerun-tasks` 跑 `:app:testDebugUnitTest`：317 tests / 0 skipped / 0 failures，BUILD SUCCESSFUL；同条件 `:app:assembleDebug` 在 `:app:verifyAsrAssets` FAILED，错误同时列出模型/JNI 缺失并附 `python3 scripts/fetch_asr_models.py` 指引。
- 恢复资产后 `:app:assembleDebug --offline` BUILD SUCCESSFUL，APK 129,576,891 bytes，`assets/asr/model.int8.onnx`、`tokens.txt` 与 4 个 `arm64-v8a` JNI 库均在包内。
- `pytest tests/unit/test_asr_model_fetch.py -q`：7 passed。
- 设备侧复核沿用：最终 APK 的模型/tokens SHA 与 arm64 JNI 库、`AiOuOfflineAsr` 的 `offline paraformer model loaded`、60 秒 `released after idle` 及 `com.aiou.agent` 启动设置日志；用户 02:00 豁免记录见 `docs/tasks/t0119_embedded_offline_paraformer_asr/progress.md`。

## Findings

本轮 0 条。

## 结论

- 前轮 finding 复核：
    - f0001 已消除：无资产 `:app:testDebugUnitTest` 317 项全通过；同条件 `assembleDebug` 在 `:app:verifyAsrAssets` 失败并给出拉取指引；有资产 `assembleDebug --offline` 成功。
    - f0002 已消除：`preheat without transcribe releases after idle` 与 `FakeFactory.releases` 计数断言通过；引擎 9 项全绿。
    - f0003 已消除：`FLAG_START → preloadAsync` 运行时接线、重复预热复用、预热中硬急停取消均有真实用例；f0008 修复后旧 30 秒阻塞实现会在 2 秒内超时失败。
    - f0004 已消除：`ASSET_CHECKSUM`、factory 初始化 `LOAD_FAILED`、`EMPTY_TEXT` 三个分支均有断言并通过。
    - f0005 已消除：fake tar 覆盖 `install_model` / `install_android_libs` 与校验失败，7 项通过；真实缓存 `skipif` 保留为可选集成，fake tar 已覆盖同一生产逻辑，不构成覆盖缺口。
    - f0006 已消除：缺失分支断言 voice 灯、`reason` 文案与未就绪灯；通过。
    - f0007 按用户授权关闭：`progress.md` 02:00 记录用户明确豁免取消口令/中英混合/释放后重载；AC-0005 记 `trust_prior`，不再要求补验。
    - f0008 已消除：用例现在先提交 `transcribe`，等待 100ms 让调用线程进入 `awaitPreload(stop)` 轮询，再从另一线程触发 stop；`pending.get(2s)` 与 `<1_500ms` 断言可区分旧 30 秒阻塞实现。100ms 是等待窗口的时序假设，连续 3 次运行稳定；若要进一步降低 CI 抖动，可用 `preloadEntered` latch 替代 sleep，但本轮不构成 finding。
- 改测方向复核：无「迁就实现」的改测。删除 `AsrClientTest` / `WavEncoder` / HTTP ASR 断言属规格要求；`ReadinessCheckupTest` 增补灯位/文案断言是增强；`OfflineAsrEngineTest` 的 `hard stop during preheat` 是从假绿改为真实等待窗口的修正。
- 本轮新发现：0 条。
- 未进表的提示：
    - 一次无资产全量 `:app:testDebugUnitTest` 曾出现 Gradle BUILD FAILED，但 XML 记录 275 tests / 0 failures / 0 errors，随后 `--rerun-tasks` 强制重跑 317 tests / 0 failures 通过，未复现；低置信度 CI 抖动，建议关注，不作为 finding。
    - 可选覆盖扩展：`OfflineAsrEngineTest` 的 `var now` 由测试线程写入、调度线程读取，缺少同步（建议 `AtomicLong`，当前有小概率 flake）；`test_install_model_rejects_checksum_mismatch` 只覆盖 model 校验失败，tokens/JNI 缺成员失败未覆盖；`ApkAsrAssetProvider` 真实 SHA/原子落盘仍无直接测试；体检就绪分支文案、设置页 ASR 控件缺失、`AgentState` 快照不含旧 `asr_*` 字段仍只有编译期/间接覆盖。
    - `StandaloneRuntimeWiringTest` 新增用例只断言 `engine.isLoaded()`，未测量 `onBleAudioPacket` 是否非阻塞；后台并行预热的非阻塞性仍靠代码结构保证。
    - `tests/unit/test_asr_model_fetch.py:51-62` 的真实缓存 `skipif` 为可选集成用例；fake tar 已覆盖同一生产逻辑，本轮不按危险模式出 finding。
- 总体判断：前轮全部 finding 已消除，AC-0001~0004 的 JVM/构建/脚本证据可由本轮复跑支撑，AC-0005 按用户 02:00 豁免判 `trust_prior`；test 轴无未解决 critical/important，本轮 PASS。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`OfflineAsrEngineTest` 9 项覆盖 PCM 归一化、空音频、缺失资产、校验失败、初始化失败、空文本与成功转写；设备日志证明「打开设置」中文转写并执行，静音帧由既有协调器测试拦截。
- AC-0002：TICK-VALID，re_verified。预热完成释放计数、FLAG_START 运行时接线、重复预热复用、空闲重载与预热中硬急停（先进入 `awaitPreload(stop)` 再触发 stop）均通过；9 项引擎测试与全量 317 项 JVM 单测全绿。
- AC-0003：TICK-VALID，re_verified。全仓无 `asrBaseUrl/asrApiKey/asrModel/AsrClient/AsrConfig/WavEncoder/SECTION_ASR/etAsr*/btnCopyVlmToAsr` 残留；体检缺失分支断言 voice 灯与 `reason` 文案，全量单测通过。
- AC-0004：TICK-VALID，re_verified。无模型资产时 `:app:testDebugUnitTest` 317 项全通过、`:app:assembleDebug` 在 `:app:verifyAsrAssets` 失败并列出缺包与拉取指引；有资产时 `assembleDebug --offline` 成功；`pytest tests/unit/test_asr_model_fetch.py` 7 项通过。
- AC-0005：TICK-VALID，trust_prior。依据最终 APK（模型/tokens SHA、arm64 JNI）、离线「打开设置」、`offline paraformer model loaded` 与 60 秒 `released after idle` 日志，以及用户 2026-12-09T02:00 明确豁免取消口令/中英混合/释放后重载子项；不再要求补验。

coverage = 4 / 5

verdict: PASS

## Round 4 (2026-12-09T03:07:58+08:00)

reviewed_scope: 36372bc88808f9ed

### 本轮复验

- `OfflineAsrEngineTest` 由 9 项增至 10 项，连续 3 次 `--rerun-tasks` 均 BUILD SUCCESSFUL、0 skipped / 0 failures；新增 `shutdown during preload releases the created handle` 通过。
- 新用例复核（`src/app/src/test/java/com/aiou/agent/voice/OfflineAsrEngineTest.kt:273-313`）：factory 用 `createEntered` 确认已进入不可中断的 `create`，`engine.shutdown()` 后再 `gate.countDown()`，断言 `releases == 1` 且 `engine.isLoaded() == false`。旧 `ensureLoaded()` 慢路径在 shutdown 后仍会发布句柄且 releaseScheduler 已关闭，`releases` 保持 0 / `isLoaded` 为 true，该用例会失败，故能真实覆盖 f0010 的关闭期泄漏。
- 无模型资产条件下 `:app:testDebugUnitTest --rerun-tasks`：318 tests / 0 skipped / 0 failures，BUILD SUCCESSFUL；同条件 `:app:assembleDebug` 在 `:app:verifyAsrAssets` 按预期失败，错误列出缺失模型与 JNI 并附拉取指引。
- 恢复资产后 `:app:assembleDebug --offline` BUILD SUCCESSFUL，APK 129,576,891 bytes，`assets/asr/model.int8.onnx`、`tokens.txt` 与 4 个 `arm64-v8a` JNI 库均在包内。
- `pytest tests/unit/test_asr_model_fetch.py -q`：7 passed。
- 设备侧 AC-0005 证据沿用：最终 APK、`offline paraformer model loaded`、60 秒 `released after idle`、`com.aiou.agent` 启动设置日志；用户 02:00 豁免记录见 `docs/tasks/t0119_embedded_offline_paraformer_asr/progress.md`。

## Findings

本轮 0 条。

## 结论

- 前轮 finding 复核：
    - f0001 已消除：无资产 `:app:testDebugUnitTest` 318 项全通过；同条件 `assembleDebug` 在 `:app:verifyAsrAssets` 失败并给出拉取指引；有资产 `assembleDebug --offline` 成功。
    - f0002 已消除：预热无转写的空闲释放与 `FakeFactory.releases` 计数断言通过。
    - f0003 已消除：FLAG_START 运行时接线、重复预热复用、预热中硬急停均有真实用例；f0008 用例通过。
    - f0004 已消除：`ASSET_CHECKSUM`、初始化 `LOAD_FAILED`、`EMPTY_TEXT` 分支均有断言并通过。
    - f0005 已消除：fake tar 覆盖 `install_model` / `install_android_libs` 与校验失败，7 项通过；真实缓存 `skipif` 仅为可选集成。
    - f0006 已消除：体检缺失分支断言 voice 灯、`reason` 文案与未就绪灯；通过。
    - f0007 按用户授权关闭：`progress.md` 02:00 记录用户明确豁免取消口令/中英混合/释放后重载；AC-0005 记 `trust_prior`。
    - f0008 已消除：预热中硬急停先进入 `awaitPreload(stop)` 轮询再触发 stop，旧 30 秒阻塞实现会超时失败。
- 改测方向复核：无「迁就实现」的改测。`AsrClientTest` / `WavEncoder` / HTTP ASR 断言删除属规格要求；`ReadinessCheckupTest` 灯位/文案断言是增强；`shutdown during preload` 是新增真实异步用例。
- 本轮新发现：0 条。
- 未进表的提示：
    - 新用例的 `var releases` 与既有 `var now` 均由非测试线程写入、测试线程读取，缺少同步；建议改为 `AtomicInteger` 以消除潜在 flake（本轮连续 3 次通过，未作为 finding）。
    - `ApkAsrAssetProvider` 真实 SHA/原子落盘、`install_android_libs` 缺成员失败、体检就绪分支文案、设置页 ASR 控件缺失与快照不含旧 `asr_*` 字段仍属可选覆盖扩展。
- 总体判断：f0010 修复有真实 shutdown-during-preload 用例支撑，全部前轮 finding 已消除；本轮无未解决 critical/important，test 轴 PASS。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`OfflineAsrEngineTest` 10 项覆盖 PCM 归一化、空音频、缺失/损坏资产、初始化失败、空文本、成功转写与关闭期句柄释放；设备日志证明「打开设置」中文转写并执行。
- AC-0002：TICK-VALID，re_verified。预热成功释放、预热无转写释放、FLAG_START 接线、重复预热、空闲重载、预热中硬急停与 shutdown-during-preload 均通过；全量 318 项 JVM 单测全绿。
- AC-0003：TICK-VALID，re_verified。全仓无 `asrBaseUrl/asrApiKey/asrModel/AsrClient/AsrConfig/WavEncoder/SECTION_ASR/etAsr*/btnCopyVlmToAsr` 残留；体检缺失分支断言 voice 灯与 `reason` 文案，全量单测通过。
- AC-0004：TICK-VALID，re_verified。无模型资产时 `:app:testDebugUnitTest` 318 项全通过、`:app:assembleDebug` 在 `:app:verifyAsrAssets` 失败并列出缺包与拉取指引；有资产时 `assembleDebug --offline` 成功；`pytest tests/unit/test_asr_model_fetch.py` 7 项通过。
- AC-0005：TICK-VALID，trust_prior。依据最终 APK（模型/tokens SHA、arm64 JNI）、离线「打开设置」、`offline paraformer model loaded` 与 60 秒 `released after idle` 日志，以及用户 2026-12-09T02:00 明确豁免取消口令/中英混合/释放后重载子项；不再要求补验。

coverage = 4 / 5

verdict: PASS
