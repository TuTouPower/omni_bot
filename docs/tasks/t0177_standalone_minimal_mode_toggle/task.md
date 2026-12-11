# Task spec

## 背景

- 来源：用户 2026-12-11 提出「设置里在极简版与全功能版之间切换」；选型先行 t0176（模型动态下载瘦身），本条承接运行时切换形态。
- 内容（待立项细化）：standalone 包内设置开关切换极简模式——主页换 bridge 同款一屏三步面板、端侧任务/语音路由按 bridge 语义收口（501/不可用）、就绪判定按极简口径呈现；全功能包内极简模式与 bridge 双变体并存评估（分发包体、固件内置镜像驱动差异）。
- 现状依据：`BuildConfig.EDITION` 编译期常量驱动路由门禁（`api_edition.kt`）；`BridgeHomeActivity` 仅在 bridge 源集；两变体同 applicationId、共享加密快照，重装互换已实证配置保留（t0157）。
- 2026-12-11 用户裁定：设置内切换且**默认极简版**——新装默认极简面板与极简路由语义，切全功能由用户主动在设置中开启、选择持久化；ASR 模型下载（t0176）在切全功能/首次需要语音识别时触发，极简默认态不下载。

## 契约区

### 范围

- 配置新增 `minimalMode`：全新安装默认 `true`（极简）；存量配置缺字段解码为 `false`（全功能，升级行为不变）；编解码往返保持；备份导入保留当前设备侧选择（不被备份覆盖）。
- 入口：`BridgeHomeActivity` 下沉主源集（bridge 变体继续经其清单作 launcher）；standalone 的 `MainActivity` 在极简时重定向到极简面板（含新意图重定向）；极简面板在 standalone 下提供设置入口（bridge 变体下隐藏该入口）。
- API 门禁：极简开时 `tasks`、`vlm-profiles`、`wake-words` 与 `voice/listen|transcript` 路由回 501 `UNSUPPORTED_IN_MINIMAL_MODE`（与 bridge 不支持语义同族）；其余路由（health/observation/peripheral 等受控端能力）不变。
- 设置：主设置页加「极简模式」开关（默认开），切换即时持久化；关闭后主页与路由恢复全功能。

### 非范围

- bridge 变体不开放运行时切换（编译期恒极简，行为不变）。
- 唤醒词硬件触发与固件能力不变（极简仅收口 UI 入口与上述 API 路由）；JNI/模型下载机制不变（t0176）。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [x] AC-0001：新鲜 `AgentConfig` 默认 `minimalMode=true`；旧存档 JSON 缺 `minimal_mode` 字段时解码为 `false`；含字段往返编解码保持一致。
- [x] AC-0002：极简开时 `tasks`/`vlm-profiles`/`wake-words`/`voice/listen`/`voice/transcript` 路由回 501 `UNSUPPORTED_IN_MINIMAL_MODE`，而 health、observation、peripheral 等受控端路由仍正常；极简关时上述路由恢复非 501 语义。
- [x] AC-0003：设置开关切换极简模式即时持久化（落盘后回读一致）；`MainActivity` 在极简开时重定向到极简面板、关时正常展示聊天主页；极简面板在 standalone 下有设置入口、在 bridge 下该入口隐藏。
- [x] [deploy] AC-0004：现有安装升级后默认保持全功能（聊天主页不变）；设置中开启极简后回桌面进入 App 为极简面板且任务 API 回 501；关闭极简后聊天主页与任务 API 恢复。
- [x] AC-0005：`:app:testStandaloneDebugUnitTest`、`:app:testBridgeDebugUnitTest` 与 `:testapp:testDebugUnitTest` 全绿，bridge 结构门禁不变。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- AC-0004：真机升级与切换行为不可自动单测，以升级安装前后主页/面板形态与 API 回执对照落盘 `evidence/` 替代验证；其余 AC 可自动测试。

## 上下文区

- 关联 spec：docs/specs/standalone_voice_assistant.md
- 来源：用户 2026-12-11 裁定（默认极简、设置内切换）

### 有意不测

- 无。

### 测试策略

- JVM 单测（编解码默认值/迁移、路由门禁）+ 双变体构建 + 真机升级切换黑盒。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

- 无

### 风险与回退

- 风险：存量升级被误切极简（解码默认必须为 false）、极简开时设置入口不可达导致无法切回、路由门禁误伤受控端能力。
- 回退：字段默认收紧或移除开关行即恢复全功能现状；极简面板保留设置入口作为逃生通道。

### 依赖与约束

- 前置：t0176 模型动态下载已合并（极简默认态不触发模型下载）；现有真机安装为存量升级路径（解码默认全功能）。

### Finalization 时更新的 blueprint

- `docs/specs/standalone_voice_assistant.md`：tasks 清单登记 t0177 并同步运行时极简模式口径；`docs/blueprint/testing.md` 同步结论。
