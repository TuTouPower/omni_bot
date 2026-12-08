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
