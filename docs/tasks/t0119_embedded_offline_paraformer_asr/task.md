# Task spec

## 背景

当前欧宝手机端（`src/app`）的语音转文字链路通过 `AsrClient` 将外设回传的 16kHz 单声道 PCM 经 `WavEncoder` 封装为 WAV 后，上传至用户额外配置的云端 OpenAI 兼容 `/v1/audio/transcriptions` 接口。这一方案增加了不必要的外部接口密钥配置、网络依赖与隐私暴露，也让设置页与运行体检夹带多余的语音密钥报错与复用逻辑。

本项目 `VoiceStreamAssembler` 已直接输出 16kHz 16-bit 单声道 PCM，与端侧离线语音识别模型的原生输入格式完全一致。用户已明确选定 **Paraformer-zh-small（int8，约 79 MB）** 并将其直接打包进 APK 内置使用，**彻底移除全部云端 HTTP ASR 代码、配置、UI 与历史兼容负担**，在保留后台闭眼待命零模型内存占用的前提下，实现开箱即用、离线低延迟的端侧中文与常见中英混合指令识别。

## 契约区

### 范围

- 将手机端语音识别替换为 App 内置离线 Paraformer-zh-small（int8）识别引擎（基于 `sherpa-onnx` Android 运行时，仅保留目标 ABI 控体积），模型资产随 APK 打包内置，首次使用按需解压校验至应用私有目录后以文件路径加载。
- 实现本地离线识别器生命周期管理：后台待命阶段零加载（模型内存零常驻）；收到 BLE 语音 `FLAG_START` 时在后台线程并行预热模型以掩盖冷加载耗时；`FLAG_END` 后直接消费 16kHz 16-bit 单声道 PCM 样本推理；支持 `HardStopController` 取消与语音急停口令；任务结束连续空闲超过释放阈值或语音运行时关闭时主动释放原生资源，后续新语音到达可自动重加载。
- **彻底清理全部废弃云端 ASR 资产（零兼容负担）**：
    - 删除云端 HTTP `AsrClient` / `AsrConfig`、`StandaloneVoiceRuntime` 中的 `asrHttpClient` 传参、仅为云端 WAV 上传存在的 `WavEncoder` 及对应云端单测（如 `AsrClientTest`）；`VoiceDialogCoordinator` 改为直接消费解码后的 PCM `VoiceCapture`。
    - 从 `AgentConfig`、`AgentState`、`LocalAgentStore`、设置页布局与逻辑中彻底删除 `asrBaseUrl` / `asrApiKey` / `asrModel` 字段、`etAsrBase` / `etAsrKey` / `etAsrModel` / `btnCopyVlmToAsr` 控件与 `SECTION_ASR` 路由，不保留旧字段迁移或兼容层。
    - 更新运行体检项「语音识别与板载唤醒词」，删除云端密钥/URL 检查字段与分支，改为直接校验内置离线语音模型资产就绪状态，缺失或异常时给出可诊断错误提示。
- 提供可离线复现的模型获取与校验脚本（固定模型版本与 SHA-256 校验和，不将 ~79 MB 二进制模型直接提交入 Git 历史），对接 Gradle 构建打包进 APK 内置资产（禁用资产二次压缩以减少运行期解压开销），并同步更新构建文档。

### 非范围

- 不保留云端 HTTP ASR 开关、兼容层或旧 `asr_*` 配置字段迁移代码。
- 不接入 Android 系统 `SpeechRecognizer` API，不申请手机系统麦克风权限，不改变 ESP32-S3 私有 BLE 语音回传协议与外设唤醒词模型。
- 不实现流式边说边出字幕 UI（沿用整句收音后转写的简洁状态机）。
- 不新增额外标点恢复模型（识别文本直接作为语义指令交由多模态大模型或急停关键词判定）。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [x] AC-0001：端侧离线语音识别器直接消费外设回传解码后的 16kHz 单声道 16-bit PCM 音频，离线完成中英文口语指令转写并返回文本；对空音频、近似无声帧或未识别出有效文字返回结构化空文本错误，对内置模型资产缺失、损坏或初始化失败返回可诊断错误且不崩溃。
- [x] AC-0002：离线模型遵循按需懒加载与低内存待命生命周期——App 后台待命初始化阶段不加载识别器；收到语音流开始帧时在后台线程并行预热模型，整句收音结束后复用已就绪实例完成转写；在途预热或推理收到硬急停/取消信号时立即中止当前转写流程且不触发后续任务执行；连续空闲超过释放阈值或语音运行时关闭时主动释放原生识别器资源，后续新语音到达可自动重新加载并正常转写。
- [x] AC-0003：彻底移除云端 HTTP ASR 客户端、WAV 封装、云端 ASR 配置模型/持久化字段、设置页语音密钥输入与复用控件及对应体检项；设置页仅保留多模态视觉模型配置，运行体检直接核验内置离线语音模型资产就绪状态并在资产缺失或损坏时展示可诊断错误，端侧快照与口令备份仅序列化当前生效字段。
- [x] AC-0004：提供带完整性校验的模型拉取与打包构建链路——首次拉取并校验模型资产后可在断网条件下重复完成 `:app` Debug APK 内置打包；未拉取模型资产时 `:app` JVM 离线单测门禁仍可全部通过，实际打包 APK 缺少必需模型资产时在构建期给出明确缺包与拉取指引错误而不产出残缺安装包。
- [x] [deploy] AC-0005：在断电脑且断开外网（仅开启蓝牙）的魅族 20 真机与 ESP32-S3 合一外设上，无需任何云端 ASR 配置即可经外设麦克风唤醒说出中文及中英混合指令并准确转写，语音取消口令可触发急停；静置超过空闲释放窗口后观测到识别器释放日志，再次唤醒可正常重新加载并完成转写。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- AC-0005：涉及 ARM64 真机 JNI 原生推理、外设真实麦克风 BLE 音频流与断网端到端体验，JVM/Robolectric 离线环境无法运行 ARM64 `.so` 推理与真实蓝牙声学链路；替代验证为离线 JVM 单测通过可替换识别引擎接口完整覆盖 PCM 转换、懒加载/预热/`FLAG_START` 并发取消/空闲释放/资产校验/设置与体检 UI/无云端配置快照往返，真机验证按 `AC-0005` 在魅族 20 上实测并留存日志证据。

## 上下文区

- 关联 spec：docs/specs/standalone_voice_assistant.md
- 来源：无（用户明确要求替换为 APK 内置 Paraformer-zh-small 离线本地模型，不保留云端 ASR 与历史兼容代码）

### 有意不测

- 不在 JVM 离线单测中直接加载 ARM64 原生 `.so` 与 79 MB 模型文件执行全量推理（JVM 宿主为 macOS，无法直接加载 Android `arm64-v8a` JNI 动态库，相关原生推理、真实语音字准率与内存回收由 `[deploy] AC-0005` 真机验收覆盖）。
- 不在自动测试中发起真实外部模型下载网络请求（模型拉取脚本的校验和比对、缓存命中离线复用与缺包错误分支以本地临时目录替身单测验证）。

### 测试策略

- **PCM 与离线识别器生命周期单测（`:app:testDebugUnitTest`）**：通过可注入引擎工厂/时钟/资产提供器验证：16-bit LE PCM 转归一化浮点数组正确性、空音频与静音拦截、初始化期零加载、`FLAG_START` 触发并行预热与 `FLAG_END` 复用、预热或推理中收到 `HardStopController` 取消后不触发任务、空闲超时释放及再次唤醒重加载、资产缺失/校验失败时的可诊断错误与非崩溃兜底。
- **配置、存储、备份与 UI 回归单测（`:app:testDebugUnitTest`）**：整体删除失效的云端 `AsrClientTest` 与 `WavEncoder` 测试，更新 `StandaloneRuntimeWiringTest`、`VoiceDialogCoordinatorTest`、`ReadinessCheckupTest`、`OmniVisualAndEndToEndTest` 等用例，验证云端 ASR 控件与配置字段已彻底清除、离线模型就绪体检项（就绪/缺失错误）文案与状态灯、以及新精简配置的加密快照与口令备份往返正确。
- **模型打包与构建脚本单测（`tests/unit/`）**：覆盖模型资产清单校验、SHA-256 校验失败拒绝、缓存命中离线复用与缺包报错退出码。
- **全量门禁**：按 `docs/blueprint/testing.md` 运行 `test_cmd`（含下载模型缓存后的 `:app:assembleDebug`、`lintDebug`、JVM 单测、Python 单测与模板契约测试），并在真机可用时完成 `AC-0005` 离线实测。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

- 已核实（2026-12-09）：`sherpa-onnx v2.0.3` Android 预编译包 `sherpa-onnx-v2.0.3-android.tar.bz2`（SHA-256 `2a30b222abae6d5cf544df4a1c27944279449c25dbb9c755097189cb45db1df0`）提供 `jniLibs/arm64-v8a/{libonnxruntime.so,libsherpa-onnx-jni.so,libsherpa-onnx-c-api.so,libsherpa-onnx-cxx-api.so}`；Kotlin API 取自同版本 `sherpa-onnx/kotlin-api`（`OfflineRecognizer` / `OfflineStream` / `FeatureConfig` / `OfflineModelConfig` / `OfflineParaformerModelConfig`），包名 `com.k2fsa.sherpa.onnx`，`System.loadLibrary("sherpa-onnx-jni")`；仅打包 `arm64-v8a`，模型从应用私有目录以文件路径加载（`assetManager=null`），与 AGP/JDK 17/`targetSdk=35` 的 Gradle 编译由本 task 门禁验证。
- 已核实（2026-12-09）：模型归档 `sherpa-onnx-paraformer-zh-small-2024-03-09.tar.bz2`（官方 URL `https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-paraformer-zh-small-2024-03-09.tar.bz2`，SHA-256 `da92b3db5218c5be53aad53e57d1b6e63e7fc98a0e054fbdd6dbe18e9c6b1450`）；归档内 `model.int8.onnx`（约 78 MB，SHA-256 `3ef6c19369b912f7caf3cef8e545c5ccd1a33d9d7ec792a46668dc41c4b229ec`）与 `tokens.txt`（SHA-256 `4b2d964e18b9cf139b473003b6698fb2ed9a2a5ec55b93daa677b28f578897aa`）。魅族 20 真机冷加载耗时与峰值内存、识别字准率由 AC-0005 实测记录。

### 风险与回退

- 风险：内置 ~79 MB 模型与 `arm64-v8a` 运行时库将使 APK 体积增至约 100 MB，且首次启动从 APK 解压模型到私有目录需要数百毫秒至 1 秒级 I/O；若未正确配置空闲释放或异常路径遗漏 `release()`，原生堆内存可能长期驻留导致国产 ROM 杀后台。
- 回退：通过 `abiFilters += "arm64-v8a"` 与仅打 `model.int8.onnx` + `tokens.txt` 严格控体积；首次解压按资产版本标记与 SHA-256 原子落盘（临时文件校验后 rename），避免半写损坏；原生句柄统一由单所有权托管类在 `try/finally`、空闲定时器与 `shutdown()` 三处兜底释放，并记录可诊断日志便于真机核验内存回落。

### 依赖与约束

- 无前置 `depends_on` 依赖；与 `t0118` 存在重叠改动面（`readiness_actions.kt`、`readiness_checkup.kt`、`chat_stream_renderer.kt`、`AgentSettingsActivity.kt`、`standalone_agent_host.kt` 及对应单测），已登记 `conflicts_with: t0118`，不宜并行执行。
- 严格遵守 `AGENTS.md` 红线：不申请无障碍 `canPerformGestures`、不申请系统麦克风权限（音频唯一来源仍为 ESP32 BLE 通道）、不注册实体键盘描述符。
- 不将 79 MB 模型二进制提交进 Git 仓库，采用固定版本 + SHA-256 校验脚本拉取至 `.gitignore` 忽略目录并在 Gradle 构建期打入 APK `assets/`（与 `src/firmware/build.sh --download-models` 仓内范式一致）。

### Finalization 时更新的 blueprint

- `docs/blueprint/architecture.md`：更新语音链路说明，移除 OpenAI HTTP `AsrClient`、`WavEncoder` 与云端 ASR 配置，改为 App 内置离线 Paraformer-zh-small 识别器（直接消费 16kHz PCM、`FLAG_START` 并行预热、空闲超时自动释放）。
- `docs/blueprint/testing.md`：补充端侧离线 ASR 模型下载前置步骤（类似固件 `--download-models`）、JVM 离线单测覆盖范围与真机断网离线语音验收流程。
- `docs/specs/standalone_voice_assistant.md`：更新「极简外部接口」描述，外部接口收敛为仅用户配置的多模态大模型接口，语音识别与语音播报全部在手机本地离线完成，并在 front matter `tasks` 中登记 `t0119`。
