# Task spec

## 背景

当前欧宝（`src/app`）仅作为本机单聊语音/文字助手独立运行，未向外部 Agent 暴露统一控制接口，无法由电脑或局域网内的其他 Agent 直接驱动手机执行任务或原子操控；同时端侧 `RiskGuard`、`ActionGuardrailState`、`ObservationIndexer`、`ElementTargetResolver`、`TextInputRouter` 与 `PromptAssembler` 默认强制拦截密码框、支付/转账/付款/删除等高风险词、来电界面、`FLAG_SECURE` 窗口及自身界面操作，缺乏供用户按需彻底关闭风险拦截的开关。

用户明确要求：

1. 在设置页新增 **「开放 API」** 开关（默认关闭）与 **「风险拦截」** 开关（默认开启）。
2. 开启「开放 API」后，通过受 Bearer Token 鉴权的 HTTP API 对外开放 App 的全部能力（任务级异步驱动 + 原子级观测与操控 + App 自身全部功能与配置读写），同时继续严格遵守硬件边界（所有触控经 ESP32 外设硬件执行，严禁声明无障碍 `canPerformGestures`），并采用极简全局单执行互斥规则（同一时间仅允许 1 个任务或 1 个原子操作，其余执行请求直接拒绝，仅只读查询与急停豁免）。
3. 当用户手动关闭「风险拦截」后，软件与执行层面彻底放开、不做任何风险拦截或人为阻拦，尽力配合完成用户或外部 Agent 下达的全部手机操控指令（包括输密码、付款、拍照、操作设置等）。
4. 在 `.agents/skills/` 下新建独立 Skill 文档，完整说明 API 鉴权与所有端点用法，供其他 Agent 直接挂载操控手机。

## 契约区

### 范围

- **设置页与端侧配置持久化（默认安全、显式放开）**：
    - 在配置模型、加密快照、口令备份与设置页中新增 **「开放 API」**（默认关闭）、**「风险拦截」**（默认开启）、API 监听端口及高强度随机 `Bearer Token`（支持查看、一键复制与重新生成/吊销，开启「开放 API」时在设置页展示当前可访问地址与端口）。
- **受控 HTTP API 服务与极简互斥调度**：
    - 由无障碍前台保活服务托管内置 HTTP API 服务，随「开放 API」开关启停；除需鉴权外，所有接口强制校验 `Authorization: Bearer <token>`，未带或错误 Token 返回 `401`。
    - **全能力端点开放**：
        - **任务级**：异步创建并启动任务（返回 `task_id`）、查询任务状态与结果、回复 `ask_user` 追问、急停当前任务；
        - **原子级**：获取当前屏幕观测（按需截图与 `@编号` 控件树）、点击、长按、滑动、输入、按键、启动应用、返回与回桌面（底层统一经现有执行器与 ESP32 外设硬件通道完成）；
        - **App 自身全部功能与配置**：外设连接/解绑/状态、切换板载唤醒词、语音 TTS 播报、触发外设收音、查询与清理任务历史、读取与修改设置及配置项。
    - **极简全局互斥锁**：同一时间全机仅允许运行 `1` 个任务或 `1` 个原子操作；执行期间收到任何新的任务或原子操作请求直接拒绝（返回 `409 Conflict`）。仅**只读状态查询接口**与**急停接口**豁免互斥锁（急停随时可触发并释放占用）。
- **可彻底关闭的「风险拦截」体系**：
    - 「风险拦截」保持开启时，维持既有所有端侧安全门禁与护栏。
    - 用户关闭「风险拦截」后，软件层彻底解除全部风险阻拦：解除 `RiskGuard` 对密码框、高风险关键词（支付/转账/付款/删除/密码）、来电界面、包名围栏与 `FLAG_SECURE` 标记的停手拦截；解除 `ActionGuardrailState` 对来电横幅与自身界面的拦截；解除 `ObservationIndexer` / `ElementTargetResolver` 对密码框定位与点击的限制；解除 `TextInputRouter` / `AccessibilityNodeFieldInspector` 对密码框清空、写入、回读校验与提交的限制；并同步调整 `PromptAssembler` 提示词，不再指令模型遇密码或支付主动停手。
- **外部 Agent Skill 文档**：
    - 在 `.agents/skills/omni-bot-api/SKILL.md` 新建独立 Skill，清晰说明前置条件（手机端开启「开放 API」与获取地址/Token）、鉴权头、任务级/原子级/App 自身全部接口的参数与响应格式、`409` 互斥拒绝语义，以及任务级与原子级的选用策略。

### 非范围

- 不申请无障碍 `canPerformGestures` 手势注入权限，不启用外设实体键盘描述符（所有触控与键盘绕过保持既有硬件执行边界）。
- 不内置公网穿透、云端反向代理或自建中继客户端（局域网或 VPN/穿透网络可达性由用户自行提供）。
- 不调整 ESP32-S3 固件协议与无线/有线 HID 驱动逻辑。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [ ] AC-0001：配置与设置页提供「开放 API」（默认关闭）与「风险拦截」（默认开启）两个独立开关及 API Token 管理（生成、展示、复制、重置），二者与监听端口、Token 均通过端侧加密快照及口令备份正确往返持久化；「开放 API」关闭时不监听端口且拒绝连接，开启后展示可访问端点信息并随开关关闭即时停止监听。
- [ ] AC-0002：HTTP API 强制校验 `Authorization: Bearer <token>`（缺失或错误返回 `401`），完整开放任务级（异步下发、查状态、追问回复、急停）、原子级（屏幕观测、点击、长按、滑动、输入、按键、启动应用、返回、回桌面）与 App 自身能力（外设控制与状态、唤醒词、TTS 播报、外设收音、历史与配置读写），且全部原子触控均复用外设执行边界而不引入无障碍手势。
- [ ] AC-0003：API 与本机执行严格遵守极简全局互斥锁——同一时间仅允许 1 个任务或 1 个原子操作执行，运行期间收到其他任务或原子操作指令直接返回 `409` 拒绝；只读状态查询与急停接口不受互斥锁阻塞，急停可立即中止当前在途任务或外设动作并释放执行锁。
- [ ] AC-0004：「风险拦截」开关开启时保持原有全部拦截行为；关闭后，`RiskGuard`、`ActionGuardrailState`、`ObservationIndexer`、`ElementTargetResolver`、`TextInputRouter`、`AccessibilityNodeFieldInspector` 与 `PromptAssembler` 不再对密码框、支付/转账/付款/删除等高风险词、来电界面/横幅、自身界面、`FLAG_SECURE` 标记或包名差异触发软件拦截与提交流阻断，允许向密码框完成定位、点击、输入、清空与提交。
- [ ] AC-0005：`.agents/skills/omni-bot-api/SKILL.md` 存在且结构规范，完整准确地覆盖鉴权方式、全部任务级/原子级/App 自身 API 端点、请求与返回契约、`409` 互斥处理及「任务级 vs 原子级」决策指南，并与端侧实际接口实现一一对应。
- [ ] [deploy] AC-0006：在魅族 20 真机 + ESP32-S3 外设上，开启「开放 API」并关闭「风险拦截」后，从同一局域网客户端携带 Token 调用 API，能够实际触发：(1) 任务级下发与状态查询；(2) 原子级截图控件观测与通过 ESP32 硬件点击/输入密码框并成功提交；(3) 并发运行期间其余执行请求被 `409` 拒绝而急停立即生效。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- AC-0006：依赖真机系统网络接口绑定、真实无障碍截图/窗口输入法交互以及物理 ESP32-S3 BLE/USB 硬件动作执行，离线 JVM 环境无法替代真实无线局域网客户端与真机密码输入法行为；替代验证为通过本机回环 HTTP 测试 + Robolectric/JVM 替身完整覆盖鉴权、`409` 互斥、全端点路由、开关持久化与全部护栏放行逻辑，并在魅族 20 真机上按 `AC-0006` 实测验收。

## 上下文区

- 关联 spec：docs/specs/standalone_voice_assistant.md
- 来源：无（用户明确提出通过开放 API 与可关闭风险拦截全面开放手机及 App 操控能力，并配套外部 Agent Skill）

### 有意不测

- 不在离线单元测试中构造跨设备真实局域网穿透或真机第三方银行 App 密码键盘（仅通过本机回环 HTTP 请求与构造的 `isPassword`/`FLAG_SECURE`/`callBanner` 观测替身覆盖端侧放行逻辑，真机行为由 `[deploy] AC-0006` 覆盖）。

### 测试策略

- **HTTP API 服务与互斥单测（`:app:testDebugUnitTest`）**：在 JVM/Robolectric 下启动本地回环服务实例，验证未开开关不监听、Token 缺失/错误返回 `401`、Token 重置后旧 Token 立即失效、全量任务级/原子级/App 自身端点分发与序列化正确、任务或原子操作占用期间并发请求返回 `409`、只读与 `stop` 豁免互斥锁并立即释放占用状态。
- **风险拦截开关与密码输入端到端单测（`:app:testDebugUnitTest`）**：扩展 `RiskGuard`/护栏、`ObservationIndexerTest`/`SuperappObserverTest`、`TextInputRouter` 与 `LocalAgentRuntimeTest`，对比验证开关默认开启时全部拦截照旧生效，关闭后密码框、支付/删除等高风险词、来电、自身界面、`FLAG_SECURE` 标记与密码框 `clear_first`/`submit` 链路均畅通放行。
- **配置、加密持久化与设置页 UI 单测（`:app:testDebugUnitTest`）**：扩展 `LocalAgentStore`、备份加解密与 `AgentSettingsActivity` Robolectric 测试，验证两个新开关默认值、修改后持久化往返、开启「开放 API」展示地址/Token 与复制重置交互。
- **Skill 契约核对**：人工与脚本核对 `.agents/skills/omni-bot-api/SKILL.md` 中的路径、方法名、参数字段与状态码同服务端路由实现完全一致。
- **全量门禁**：执行 `docs/blueprint/testing.md` 定义的 `test_cmd`。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

- 无

### 风险与回退

- 风险：关闭「风险拦截」并开启「开放 API」后，外部调用方具备完整手机操控权；若互斥锁在异常路径未释放或端口在服务重启时未正确关闭，可能导致后续所有 API 调用永久卡死在 `409` 或端口绑定失败（`EADDRINUSE`）。
- 回退：所有任务与原子执行均在 `try/finally` 中严格释放互斥锁并在急停时强制复位；HTTP 服务绑定设置 `SO_REUSEADDR` 并严格托管于前台服务生命周期，关闭开关或服务销毁时立即关闭监听 socket 与活跃连接；两个新开关默认值保持安全基线（「开放 API」默认关闭、「风险拦截」默认开启），随时可在设置页一键关闭恢复。

### 依赖与约束

- 与 `t0118`、`t0119` 均存在重叠改动面（`AgentSettingsActivity.kt`、`settings_ui_builder.kt`、`standalone_agent_host.kt`、`agent_config.kt`、`local_agent_store.kt` 及设置与宿主单测），已登记 `conflicts_with`，不宜并行实施。
- 严格遵守 `AGENTS.md` 红线：绝不声明无障碍 `canPerformGestures`，不开启实体键盘描述符。

### Finalization 时更新的 blueprint

- `docs/blueprint/architecture.md`：补充端侧开放 HTTP API 服务架构、Bearer Token 鉴权、单通道互斥与急停豁免模型、可关闭风险拦截开关语义及外部 `.agents/skills/omni-bot-api` 说明。
- `docs/blueprint/testing.md`：补充开放 API 环回单测、风险拦截双态单测与真机 API 操控验收要点。
- `docs/specs/standalone_voice_assistant.md`：更新开放 API 与可关闭风险拦截配置能力描述，并在 front matter `tasks` 中登记 `t0125`。
