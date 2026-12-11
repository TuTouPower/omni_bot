# Task spec

## 背景

- 来源：用户 2026-12-11 选型「先做模型下载，JNI 内置」——standalone 包 132MB 中 ASR 模型 `model.int8.onnx` 占 81.9MB、sherpa/onnx JNI 占 33.0MB；去模型后包体约 50MB，模型安装后动态下载。
- 内容：standalone 不再把 `assets/asr/model.int8.onnx` 打进 APK（`tokens.txt` 75KB 仍内置、JNI 库仍内置）；运行时模型文件落应用私有目录 `files/asr/<版本>/`，经固定 URL + SHA-256 下载校验后原子落盘；设置页提供状态与下载入口；模型托管于本仓 GitHub Release 固定资产（公开直链，app 内常量锁定 URL 与 SHA）。
- 关联：极简模式运行时开关另立 t0177 草稿承接；手机麦手动收音空转录缺陷 t0175 独立追踪（本条下载就绪状态可为其供诊断信息）。

## 契约区

### 范围

- 构建：standalone 变体打包排除 `assets/asr/model.int8.onnx`；`verifyAsrAssets` 不再要求构建期模型文件（仍校验 tokens 与 JNI）。
- 模型提供者：已下载优先（私有目录 + marker）、APK asset 回退（开发构建遗留）、皆无时明确「模型未下载」错误码与指引；`status()` 反映就绪状态。
- 下载器：固定 URL 流式下载、SHA-256 校验、`.part` 临时文件原子重命名、单飞并发、进度回调、失败清理与取消。
- 设置 UI：离线语音模型状态行 + 下载/重试按钮，状态随下载中/就绪/失败刷新且持久。
- 托管：本仓 GitHub Release 上传模型固定资产（tag 与 URL 写入常量）。

### 非范围

- JNI 库动态加载（spike 后评估）；bridge 变体任何变化；极简模式开关（t0177）；ASR 引擎识别算法本身与 t0175 空转录根因。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [x] AC-0001：standalone debug APK 内无 `assets/asr/model.int8.onnx` 条目且 APK 文件 ≤60MB；`tokens.txt` 与四份 sherpa/onnx JNI 库仍在包内。
- [x] AC-0002：未下载且无包内资产时模型状态 `ready=false` 且详情明确未下载；收音引擎走「模型未下载」明确错误而非静默空转录；已有包内资产的旧路径（asset fallback）仍可就绪。
- [x] AC-0003：下载路径单测覆盖：成功落盘后 SHA 与常量一致、校验不符拒绝且不留正式文件、已就绪短路不重复下载、进度回调递增。
- [x] [deploy] AC-0004：真机新装本包（无模型）后设置页可下载至就绪（落盘文件 SHA 与常量一致、`status ready=true`、重启 App 后仍就绪）；该状态下手动收音转录结果如实记录（为空则归 t0175，不冒充通过）。
- [x] AC-0005：`:app:testStandaloneDebugUnitTest` 与 `:testapp:testDebugUnitTest` 全绿，bridge 变体结构门禁（`verify_apk_flavors.py`）不变。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- AC-0004：真机下载与就绪状态不可自动单测，以设备落盘文件校验、设置页状态与重启复核落盘 `evidence/` 替代验证；其余 AC 可自动测试。

## 上下文区

- 关联 spec：docs/specs/standalone_voice_assistant.md
- 来源：用户 2026-12-11 选型；t0119 内置模型与 fetch 脚本常量复用

### 有意不测

- JNI 动态加载：未验证前不做（另行 spike）；模型下载断点续传：失败整文件重下即可。

### 测试策略

- JVM 单测（本地 HTTP 服务下载全链路 + provider 状态机）+ Gradle 变体打包校验 + 真机下载就绪验证。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

- 无。托管直链为本仓公开 Release 资产，URL 与 SHA 以常量锁定；上游模型内容不变（SHA 与 fetch 脚本既有常量一致）。

### 风险与回退

- 风险：Release 资产不可达/限流、下载中断留半成品、已装旧版模型目录 marker 语义变化致重复下载。
- 回退：APK asset fallback 保留（开发构建带资产时仍可用）；下载失败清理 .part 不影响已就绪模型；设置页可重试。

### 依赖与约束

- 前置：无；与 t0175 独立（本条就绪状态供其诊断），与 t0177 极简模式承接顺序为本条先行。

### Finalization 时更新的 blueprint

- `docs/specs/standalone_voice_assistant.md`：tasks 清单登记 t0176 并同步模型分发口径；`docs/blueprint/testing.md` 同步包体与下载验证结论。
