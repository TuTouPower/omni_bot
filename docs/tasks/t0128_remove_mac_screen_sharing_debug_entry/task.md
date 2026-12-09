# Task spec

## 背景

- 来源：用户口述（2026-12-08）并在综合评审中明确拍板采用**架构彻底归一方案（Q3 方案 A）**。
- 内容：最终产品是彻底脱离电脑、手机全自承载的独立助手。App「设置 → 开发调试 → 电脑画面共享与硬急停」中的 Mac HTTPS 持续画面推流链路与仓库早期遗留的 Mac 侧 Python 决策编排（`scripts/screen_receiver.py`、`scripts/agent_runtime*.py`、`tests/e2e/e2e_agent.py`）属于过渡期双轨历史包袱，应一次性彻底移除；开发期与日常事后排查已由 `t0122`（端侧本地留存运行日志与截图）及 `t0125`（端侧开放 HTTP API）承接。多步靶场模型回归（`tests/e2e/run_regression.py`）统一迁移为通过 `t0125` 开放 API 直接驱动**手机端真实的 `LocalAgentRuntime`**，终结“Mac Python 一套编排、手机 Kotlin 一套编排”的双轨维护；同时硬急停作为核心安全能力必须完整保留。

## 契约区

### 范围

- **彻底移除手机 App 内电脑画面共享推流链路并完整保留硬急停**：
    - 从 `src/app` 删除向 Mac 持续推流截屏的全部代码、配置与界面入口（包括 `AiOuAccessibilityService` 持续推流会话、`FrameSender`、`FrameThrottlePolicy`、`encodeBitmapForMacShare`、`aiou_pairing.json` 配对导入与 `LocalAgentStore` 中的调试配对持久化字段、`--ez open_debug_share` 调试弹窗路由，以及对应失效单测）。
    - **完整保留全部硬急停能力**：前台待命通知「急停释放」（`HardStopReceiver`）、对话主页运行态红色急停底栏、跨应用贴边迷你胶囊急停、设置页硬急停按钮及开放 API 急停端点保持语义与响应延迟不变。
- **退役 Mac 侧旧双轨 Python 决策编排与画面接收服务**：
    - 删除已退役的 `scripts/screen_receiver.py`、`scripts/agent_runtime.py`、`scripts/agent_runtime_common.py`、`scripts/agent_runtime_observation.py`、`scripts/agent_runtime_action.py`、`scripts/agent_runtime_model.py`、`scripts/chinese_input.py`、`tests/e2e/e2e_agent.py`、`tests/e2e/mock_hid_bridge.py` 及仅针对这些废弃 Python 编排模块的历史离线单测（保留固件烧录构建、ASR 模型拉取、`hid_client.py` 硬件协议调试客户端、`test_testapp.py` 确定性控件靶场回归与固件/契约单测）。
- **将多步靶场模型回归（`tests/e2e/run_regression.py`）统一迁移至端侧开放 API**：
    - 重构 `tests/e2e/run_regression.py`：保留 `--seed <int|random>` 防背题动态参数化生成与复现、MobiFlow 式声明式状态验证图（`deps` AND / `next` OR）独立终态裁决与缺失节点诊断、以及五项核心操控质量指标（一次点准率、文字一次上屏率、平均完成步数、单步平均耗时、无变化卡死自救率）；
    - 执行通道改为通过 `t0125` 端侧开放 HTTP API（强制切入 `DEV_TEST` 开发测试安全围栏模式，严禁触碰第三方真实应用）向手机端真实 `LocalAgentRuntime` 下发回归目标、轮询终态并拉取 `t0122` 步骤运行日志计算五项操控质量指标。
- **全仓长期文档同步收口**：
    - 同步更新 `README.md`、`docs/blueprint/architecture.md`、`docs/blueprint/domain.md` 与 `docs/blueprint/testing.md`，彻底清理电脑画面配对推流与旧 Python 编排描述，对齐端侧单一编排内核与基于开放 API 的靶场回归说明。

### 非范围

- 不删除 `src/testapp` 靶场应用与 `tests/e2e/test_testapp.py` 确定性无模型设备回归。
- 不改变硬急停、BLE HID 外设执行、离线语音识别与端侧开放 API 契约。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [x] AC-0001：手机 App 中已无电脑画面共享配对导入、后台持续推流发帧及相关设置入口与配置字段；硬急停在通知栏「急停释放」、主页运行态急停栏、贴边悬浮胶囊、设置页硬急停按钮与开放 API 急停端点下均正常工作，触发后立即取消在途请求并向已连外设下发释放指令。
- [x] AC-0002：仓库中已彻底移除旧 Mac 画面接收端（`screen_receiver.py`）与旧 Mac Python 决策编排模块（`agent_runtime*.py` / `e2e_agent.py`）及对应废弃测试，仅保留端侧唯一一套 Agent 决策编排实现，日常门禁 `test_cmd` 与 `doctor_cmd` 全绿。
- [x] AC-0003：`tests/e2e/run_regression.py` 通过端侧开放 HTTP API（锁定 `DEV_TEST` 测试围栏模式）驱动手机端真实 Agent 执行回归场景，并基于端侧任务结果、步骤运行日志与测试靶场活动窗口状态，完整支持 `--seed` 参数化实例化、声明式状态验证图（`deps` AND / `next` OR）独立裁决及五项操控质量指标汇总输出；`tests/e2e/test_testapp.py` 确定性靶场回归保持完整可用。
- [x] AC-0004：`README.md`、`docs/blueprint/architecture.md`、`docs/blueprint/domain.md` 与 `docs/blueprint/testing.md` 已同步移除电脑画面共享配对与旧 Mac 编排操作说明，准确反映端侧全自承载架构、本地运行日志导出与基于开放 API 的回归评测流程。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

全部 AC 可自动测试

## 上下文区

- 关联 spec：docs/specs/standalone_voice_assistant.md
- 来源：用户口述立项并在综合规划中选定 Q3 方案 A（退役 Mac 双轨编排与画面推流，回归统一走端侧开放 API）

### 有意不测

- 不在离线单元测试门禁中强依赖物理真机在线（`run_regression.py` 通过本地回环 HTTP 模拟端侧开放 API 服务与 ADB 窗口快照替身完整验证 `DEV_TEST` 围栏断言、种子复现、状态验证图裁决、五项操控指标计算及异常退出码）。

### 测试策略

- **端侧去推流与硬急停回归单测（`:app:testDebugUnitTest`）**：删除仅测旧 Mac 推流的失效测试（写明退役理由），保留并验证独立待命、按需截图、`HardStopReceiver`、设置页硬急停、胶囊与主页急停及加密快照读写全绿。
- **开放 API 驱动的靶场回归单测（`tests/unit/test_e2e_regression.py`、`tests/unit/test_flow_benchmark.py`）**：基于模拟端侧开放 API 端点与步骤日志回执，验证 `run_regression.py` 自动校验/启用 `DEV_TEST` 模式、任务提交与轮询、超时急停、参数化种子生成、MobiFlow 状态验证图独立判败及五项操控质量指标计算。
- **全量门禁**：执行 `docs/blueprint/testing.md` 的 `doctor_cmd` 与 `test_cmd`。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

- 无

### 风险与回退

- 风险：`run_regression.py` 迁移至开放 API 后，若手机与运行回归脚本的 Mac 不在同一局域网或手机未插 USB，网络可能不可达；或回归异常中断时手机停留在进行中任务。
- 回退：`run_regression.py` 默认支持通过 `adb forward tcp:<port> tcp:<port>`（USB/无线 ADB 本机端口转发）或显式 `--api-url` 直连手机端开放 API，免去局域网 IP 漂移困扰；脚本 `finally` 块在中断或超时时必定调用开放 API `/stop` 急停释放并恢复测试现场。

### 依赖与约束

- 依赖 `t0120`（位于 `t0122` 运行日志留存与 `t0125` 开放 API 均落地之后执行，确保端侧日志导出与开放 API 控制面已完备就绪再移除旧 Mac 推流与双轨编排）。真机靶场模型回归评测直接使用本地 `.env` 或 `src/local.properties` 中预置的多模态大模型测试凭据（严格限定 DeepSeek 官方仅用 `deepseek-flash`、OpenCode Go 仅用 `deepseek-v4.1-flash`，严禁调用任何 Pro 或其它模型，严禁将真实密钥写入版本库）。

### Finalization 时更新的 blueprint

- `docs/blueprint/architecture.md`：删除 Mac HTTPS 推流数据流与 `agent_runtime*.py` 分层说明，归一为端侧自承载架构与开放 API 回归拓扑。
- `docs/blueprint/domain.md`：移除电脑画面共享会话与配对文件概念。
- `docs/blueprint/testing.md`：更新 `run_regression.py` 通过开放 API 驱动端侧 Agent 的验证说明。
- `README.md` 与 `docs/specs/standalone_voice_assistant.md`：更新联调与回归章节，并在 `standalone_voice_assistant.md` front matter `tasks` 中登记 `t0128`。
