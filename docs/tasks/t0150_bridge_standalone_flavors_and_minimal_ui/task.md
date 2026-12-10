# Task spec

## 背景

仓库现行单 APK 同时承载「独立随身语音 AI 助手」（内置 ~110 MB `sherpa-onnx` JNI 与 `Paraformer` 离线语音模型、声明 `RECORD_AUDIO` 与 `FOREGROUND_SERVICE_MICROPHONE` 权限、首页为单聊对话流并校验端侧 VLM 模型配置）与「开放 API 受控能力」。面向外部电脑 Agent 局域网操控无麦硬件的场景，端侧不需要大模型与离线语音识别，巨型安装包、麦克风隐私权限及半成品单聊/模型配置界面反而造成下载缓慢与交互混淆；但独立助手全部源码与单测又是后续演进的重要资产，不能直接删除。本 task 引入 Android 原生 `productFlavors`（`bridge` 极简受控版 vs `standalone` 独立全功能版），实现编译期资产/权限物理隔离、提供 `bridge` 专属一屏三步极简受控首屏，并在 `bridge` 下收敛端侧专属 API 路由。

## 契约区

### 范围

- Gradle 双变体构建（`src/app/build.gradle.kts`）：定义统一 flavor 维度下的 `bridge` 与 `standalone` 两个变体，并支持通过环境变量或 `local.properties` 注入正式 Release 签名密钥配置（未提供时保持构建诊断清晰，不硬编码私钥入库）：
    - `standalone`：保留离线 ASR 模型与 JNI 打包门禁（`verifyAsrAssets`）、16MB 带麦配套固件校验、`RECORD_AUDIO` 与 `FOREGROUND_SERVICE_MICROPHONE` 权限、既有单聊 `MainActivity`、多 VLM 配置与 `LocalAgentRuntime` 全功能；
    - `bridge`：物理排除 `assets/asr/` 与 `sherpa-onnx` / `onnxruntime` JNI `.so`（不触发 `verifyAsrAssets`，增加 `bridge` APK 体积上限门禁 `< 15 MiB`），Manifest 不含 `RECORD_AUDIO` 与 `FOREGROUND_SERVICE_MICROPHONE`（无障碍前台服务仅声明 `specialUse`），内置 `t0144` 构建的 4MB 无麦通用配套固件资产。
- `bridge` 一屏三步极简受控首屏：在 `bridge` 变体作为主启动入口，不展示单聊对话流、端侧 VLM 配置或唤醒词入口，单屏呈现：
    1. 设备身份大字卡：展示并支持编辑 `device_name` / `device_group`、当前局域网推荐访问地址 `http://<IP>:<port>`；
    2. 三项运行前置状态与一步直达操作：① 无障碍看屏服务（开启 / 一键自愈）；② 后台保活（请求忽略电池优化白名单与通知权限）；③ 外设连接（已连时区分显示 `USB 有线直连` 或蓝牙板广播名尾号及内置固件一键蓝牙升级入口；未连时提供「扫码绑板」与按 RSSI 信号排序的「选板连接」入口）；
    3. 控制主开关与底线操作：「局域网电脑控制」开关、当前 `risk_guard_enabled` 状态提示与全局红色硬急停按钮。
- `bridge` API 能力边界门禁：在 `bridge` 变体下，依赖手机端 VLM 或离线语音识别的路由（`/v1/tasks*`、`/v1/vlm-profiles*`、`/v1/voice/listen`、`/v1/voice/transcript`、`/v1/wake-words*`）统一返回 HTTP `501` 与类型化错误码 `UNSUPPORTED_IN_BRIDGE`；`GET /v1/health` 显式携带 `"edition": "bridge"`（`standalone` 为 `"standalone"`）；其余观测、原子动作、外设、离线 TTS（`/v1/speech`）、设置与日志接口完全可用。

### 非范围

- 删除任何 `standalone` 既有业务代码或单元测试。
- `t0147` / `t0148` / `t0151` 的新增开放 API 端点实现本身（在其各自 task 中实施，自动继承本 task 建立的双变体架构）。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [x] AC-0001：`./src/gradlew -p src :app:assembleBridgeDebug`（及配置签名或无签名打包任务 `:app:packageBridgeRelease`）成功产出 APK：包体积 `< 15 MiB`，APK 内不含 `assets/asr/` 与 `libsherpa-onnx*.so` / `libonnxruntime.so`，合并后的 `AndroidManifest.xml` 不含 `RECORD_AUDIO` 与 `FOREGROUND_SERVICE_MICROPHONE`，且内置 4MB 无麦通用固件资产校验通过。
- [x] AC-0002：`standalone` 变体构建与全量既有 JVM 单测（`:app:testStandaloneDebugUnitTest` 与 `:app:testBridgeDebugUnitTest`）全部通过；未拉取离线 ASR 模型时两个变体的 JVM 单测均可离线通过，`:app:assembleBridgeDebug` 无需拉取离线 ASR 模型即可直接打包成功。
- [x] AC-0003：`bridge` 首屏 Robolectric UI 测试覆盖：首屏展示设备名、局域网地址、无障碍/后台保活/外设三项状态、电脑控制开关、风险拦截状态与硬急停按钮；界面不存在聊天消息输入框与端侧大模型配置入口；改设备名与切换电脑控制开关即时落盘生效。
- [x] AC-0004：`bridge` 变体下 `GET /v1/health` 返回 `"edition": "bridge"`；调用 `/v1/tasks`、`/v1/vlm-profiles`、`/v1/voice/listen`、`/v1/wake-words` 均返回 `501` 与 `error_code="UNSUPPORTED_IN_BRIDGE"`，而 `standalone` 变体下上述端点保持既有行为不变。
- [x] [deploy] AC-0005：真机安装 `bridge` 变体 APK，核验应用权限列表无麦克风权限、首屏一屏完成无障碍与绑板并开启电脑控制，局域网电脑无鉴权访问 `/v1/health` 返回 `edition=bridge` 与正确设备/外设信息。
    - 用户豁免（2026-12-10 批准）：安装、无麦克风权限、一屏三步、电脑控制开关与 `edition=bridge` 均已真机验证；**绑板支路豁免**——验收板仍 USB 挂在 Mac，无法独立供电，且 USB 挂载会抑制 BLE 广播，手机侧无法扫到该板。绑板闭环改由 `t0155`（`bridge_home_board_bond_device_verify`）在控制板独立供电后补验。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- AC-0005：真机安装、系统应用权限展示与真实局域网联调需物理手机验证，以真机首屏截图、包信息摘录与局域网 `curl /v1/health` 留证替代，登记于 `progress.md`。其余 AC 均可由 Gradle 打包产物检查与 JVM/Robolectric 测试自动验证。

## 上下文区

- 关联 spec：docs/specs/lan_bridge_fleet_control.md
- 来源：无

### 有意不测

- 应用商店渠道上架审核元数据：本仓只验证构建产物、权限清单与签名注入机制。

### 测试策略

- 构建产物结构测试：新增 Python/Gradle 校验脚本或单测检查 `bridge` APK zip 条目（零 ASR 模型/JNI、含 4MB 固件清单、体积 `< 15 MiB`）与合并 Manifest 权限集。
- JVM & Robolectric 测试：双 flavor 单测均纳入 `testing.md` 门禁，`bridge` 专属首屏状态渲染、交互动作与 `UNSUPPORTED_IN_BRIDGE` 路由矩阵全覆盖。
- 真机验证：魅族 20 安装 `bridge` 包走通三步就绪与局域网探活（注意遵守 `AGENTS.md` 不运行 `adb uninstall`，若同 `applicationId` 则验证保留既有加密快照升级兼容）。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

无

### 风险与回退

- 风险：`bridge` 与 `standalone` 若使用相同 `applicationId` 在开发真机交替覆盖安装时，`AgentState` 加密快照字段须完全兼容往返，绝不能因 `bridge` 未加载 VLM UI 而清空快照中已存的 `vlmProfiles`；实现必须保证 `LocalAgentStore` 保存时原样保留非本变体编辑字段。
- 回退：revert 本提交恢复单变体构建配置。

### 依赖与约束

- depends_on：t0145（依赖 `t0145` 的零鉴权电脑控制开关、mDNS、持久 `device_id`/`device_name`/`device_group`、扫码 `createBond()` 绑板能力，以及 `t0149` 传递的 USB/BLE 双模链路状态）。
- 约束：日常门禁命令同步更新 `docs/blueprint/testing.md`，确保双变体单测受持续保护。

### Finalization 时更新的 blueprint

- `docs/blueprint/architecture.md`：新增 `bridge` / `standalone` 双构建变体架构分层、资产/权限边界与端点差异表。
- `docs/blueprint/testing.md`：更新 `test_cmd` / 构建验证说明以覆盖 `bridge` 与 `standalone` 变体。
- `README.md`：补充 `bridge` 极简受控端与 `standalone` 独立助手双构建说明。
