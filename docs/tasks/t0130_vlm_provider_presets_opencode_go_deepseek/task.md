# Task spec

## 背景

- 来源：用户 2026-12-09 明确要求「新增 DeepSeek provider 和 OpenCode Go provider；用户也可以自己填 OpenAI 格式」。
- 现状：App 的 VLM 配置只有一个自由填写的接口地址、密钥与模型名；t0118 真机补验期间为绕过原网关 503，临时把 VLM 指向本机代理 `192.168.31.76:17864`，原网关配置与密钥被覆盖。需要正式的 provider 预设与 OpenCode Go 原生请求支持，避免继续依赖临时代理。
- 已核实（2026-12-09，详见 `d0010` / OpenCode Go 官方文档）：
    - OpenCode Go OpenAI 兼容 base URL：`https://opencode.ai/inference/go/openai/v1`；Go 订阅模型 `hy4-flash`（也提供 `hy4` 等）。请求必须带稳定的 `x-opencode-session` 会话头，否则返回 `MissingSessionID`；`hy4-flash` 支持 `reasoning_effort: "no_think"` 关闭思考以降低语音助手决策延迟；建议发送自定义 User-Agent（如 `aiou-agent/0.3.0`），不要使用通用 SDK/HTTP 库默认 UA。
    - DeepSeek 官方 OpenAI 兼容 base URL：`https://api.deepseek.com/v1`，模型 `deepseek-chat` / `deepseek-reasoner`。
    - 自定义 OpenAI 格式：用户自由填写 base URL、密钥、模型名，保留现有行为。
- 范围（draft，promotion 时补全 AC）：
    - App VLM 配置增加 provider 选择：OpenCode Go / DeepSeek 官方 / 自定义 OpenAI 格式；预设自动填 base URL 与默认模型，密钥始终由用户输入。
    - `VlmClient` / `VlmRequestBuilder` 对 OpenCode Go 发送稳定 `x-opencode-session`（按任务/对话稳定）、`reasoning_effort: "no_think"` 与自定义 User-Agent；不得把任何用户 API key 硬编码进仓库。
    - 旧配置迁移为自定义 provider；设置页 UI、持久化、加密备份与 readiness 摘要同步 provider/model。
- 非范围：不改语音/ASR、BLE HID、OTA 与安全护栏；不把用户密钥、真实 provider key 写入 Git 或文档。
- 参考：`t0118` 验证期间临时代理 `/tmp/aiou_go_proxy.py` 仅本地临时使用，不提交；正式实现应直接由 App 调 OpenCode Go。

## 契约区

### 范围

- App VLM 配置增加 provider 选择：OpenCode Go / DeepSeek 官方 / 自定义 OpenAI 格式；预设自动填 base URL 与默认模型，密钥始终由用户输入。
- `VlmClient`/`VlmRequestBuilder` 对 OpenCode Go 发送稳定的 `x-opencode-session` 会话头（按任务稳定）、`reasoning_effort: "no_think"` 与自定义 User-Agent。
- 旧配置迁移为自定义 provider；设置页 UI、持久化、加密备份与 readiness 摘要同步 provider/model。

### 非范围

- 不改语音/ASR、BLE HID、OTA 与安全护栏；不把任何用户 API key 硬编码进仓库、测试或文档。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [x] AC-0001：设置页可选择 OpenCode Go、DeepSeek 官方、自定义 OpenAI 三种 provider；选择预设后 base URL 与默认模型被自动填入，密钥始终由用户输入（UI 测试断言三态切换与填充结果）。
- [x] AC-0002：OpenCode Go 请求携带稳定的 `x-opencode-session`（同一任务内不变）、`hy4-flash` 时 `reasoning_effort: "no_think"` 与自定义 User-Agent（请求构建测试断言请求头/请求体）。
- [x] AC-0003：非 Go provider（DeepSeek 官方与自定义）不发送 Go 专属会话头与 `reasoning_effort`，既有 OpenAI 兼容行为不变（测试断言）。
- [x] AC-0004：旧配置升级后以自定义 provider 形态加载，原 base URL、模型与密钥保留且可发起请求；升级已加密备份的配置后 provider/model 字段完整还原（迁移测试断言）。
- [x] AC-0005：readiness 摘要与加密备份中同步呈现 provider 与模型标识（测试断言序列化结果）。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

全部 AC 可自动测试（UI、请求构建、迁移与序列化均为离线单测；不使用真实密钥或真实网络）。

## 上下文区

- 关联 spec：docs/specs/standalone_voice_assistant.md
- 来源：用户 2026-12-09 明确要求新增 DeepSeek 与 OpenCode Go provider；调研结论见 `docs/findings/d0010` 与背景核实（2026-12-09）

### 有意不测

- 真实 OpenCode Go/DeepSeek 网络连通：无可用凭据且不向仓库写入密钥，有意不测，以请求构建断言替代。

### 测试策略

- Robolectric 覆盖设置页 provider 切换、编辑回填与保存。
- 请求构建单测断言三种 provider 的 URL、请求头与推理参数差异。
- 配置迁移与备份还原用旧形态样例数据驱动。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

无

### 风险与回退

- 风险：旧配置迁移丢失密钥或模型；session 头粒度若与服务端预期不符被拒；默认模型名变更导致上游不可用。
- 回退：迁移保留原字段可回退为自定义 provider；新字段为增量字段，旧版本读取时忽略。

### 依赖与约束

- 依赖先行：`depends_on` t0133（同 VLM 编辑器/探测面，先修 generation 死写与取消再加预设）。
- 关联 spec：docs/specs/standalone_voice_assistant.md；服务端契约已核实（OpenCode Go base URL `https://opencode.ai/inference/go/openai/v1`、DeepSeek `https://api.deepseek.com/v1`，见 d0010），无未核实外部契约。

### Finalization 时更新的 blueprint

- `docs/blueprint/testing.md`：补充 provider 预设的测试覆盖条目。
