# Task spec

## 背景

外部电脑 Agent（运行于 Windows 10/11 或 macOS，支持执行本机命令行并读取本地图像文件，如各类桌面 Agent 工作台）需要做到「用户只拷入一个 Skill 文件夹、电脑零额外安装任何运行时或第三方库」即可在局域网自动发现并同时操控 10～20 台连接无麦 ESP32-S3 板的手机。现行 `.repo_template/skills/omni-bot-api/SKILL.md` 存在三处不适配：(1) 仍基于已废弃的 Bearer Token 与依赖手机端大模型的 `/v1/tasks` 主路径；(2) 设置了 `disable-model-invocation: true`（为防止本代码仓研发会话误触发），直接拷贝给终端用户的 Agent 会导致无法按自然语言自动激活；(3) 未覆盖裸机 Windows（无预装 `python3` / `jq` / `dns-sd`）的原生 PowerShell 发现、路由器组播隔离下的同网段 `/24` HTTP 探活兜底，以及 10～20 台多设备的 `batch` / `tap_element` / `/v1/screenshot` / `/v1/media` / `/v1/notifications` / `/v1/screen` 并发协同规范。

## 契约区

### 范围

- 可直接分发的用户零安装 Skill 包 `assets/user_skill/omni-bot/`：
    - `SKILL.md`：启用模型自然语言自动触发（不含 `disable-model-invocation: true`），前置条件仅要求「电脑与手机同局域网 + 手机已开电脑控制 + 系统自带命令行（macOS Bash/zsh 或 Windows PowerShell）与 `curl` + Agent 看图工具」；
    - 随附跨平台零依赖发现脚本：
        - `scripts/find_devices.ps1`（纯 Windows 10/11 内置 PowerShell / `.NET` 标准库，零外部依赖）；
        - `scripts/find_devices.sh`（macOS/Linux 原生 Shell + `curl`，当环境存在 `dns-sd` / `avahi-browse` / `python3` 时自动加速 mDNS，无 Python 时同样仅靠系统自带工具运行）及同构 `scripts/find_devices.py`；
        - 双脚本输出严格同构的 JSON 数组（含 `device_id`、`device_name`、`device_group`、`base_url`、`edition`、`busy`、`peripheral_link`、`board_name`、`discovery_source`），统一采用「mDNS `_aiou._tcp` 查询 + 同网段 `/24` 并发 `GET :8765/v1/health` 极速探活」双通道合并去重并更新本地缓存 `~/.omni-bot/devices.json`，均支持 `--simulate`（PowerShell 兼容 `-Simulate` 或 `--simulate`）自检参数输出契约样例。
- 仓内契约同步：同步重写 `.repo_template/skills/omni-bot-api/SKILL.md` 正文与全量新路由契约（仓内副本保留 `disable-model-invocation: true` 与 `agents/openai.yaml` 以免干扰本仓编码会话），并由自动化单测锁定用户分发包 `assets/user_skill/omni-bot/SKILL.md` 与仓内副本除 front matter 触发开关外正文契约完全一致、且覆盖 `OpenApiController.ROUTE_SPECS` 全部端点。
- 10～20 台多设备高效操控规范（写入 `SKILL.md`）：
    1. **发现与批量编组**：首次或连接失败时运行对应系统发现脚本，支持经 `PATCH /v1/device` 批量重命名机号与分组标签，开启 `/v1/screen/keep_awake` 防闲置息屏；
    2. **结构树优先与按需直拉二进制截图**：常规步骤调用 `GET /v1/observation`（不含截图）读取 `@编号` 控件树秒级决策；仅当空树/Canvas 自绘/异常核验时执行 `curl -s "http://<host>:8765/v1/screenshot" -o <tmp.jpg>` 并用 Agent 看图工具读取本地文件、用完即删，严禁将 Base64 图像文本塞入对话上下文；
    3. **多机并发与微批加速**：跨多台手机执行同构流程时优先使用按文本定位的 `tap_element` 与单请求多步 `POST /v1/actions/batch` 并发下发（附随机短抖动错峰，单台 `409 BUSY` 独立退避不影响其余手机），不同手机的坐标严禁跨机混用；
    4. **媒体、通知与亮屏协同**：发图文视频走 `POST /v1/media` 流式入相册，收验证码/消息走 `GET /v1/notifications`，无密码息屏走 `POST /v1/screen/wake`；明确标注 `bridge` 变体不支持 `/v1/tasks` 端侧模型循环（`501 UNSUPPORTED_IN_BRIDGE`）；
    5. **风险拦截安全红线**：调用 `PATCH /v1/settings {"risk_guard_enabled": false}` 前必须在对话中向用户明示关闭密码/支付拦截的后果并获明确同意，写入后 `GET /v1/settings` 回读确认；遇安全锁屏（`LOCKED_SECURITY_REQUIRED`）或未授权风险拦截（`403 RISK_BLOCKED`）如实请用户处理，严禁绕行盲点。

### 非范围

- 任何需用户在电脑安装的常驻守护进程、Node/Python 第三方 pip/npm 包或本地 MCP Server 二进制。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [x] AC-0001：`find_devices.sh`、`find_devices.py` 与 `find_devices.ps1` 在 `--simulate` 模式下均输出字段结构完全一致的合法 JSON 数组；针对本地启动的临时 mock `/v1/health` HTTP 服务，脚本的网段/指定子网 HTTP 探活通道无需 mDNS 即可准确发现并解析设备身份与外设尾号。
- [x] AC-0002：契约单测验证：(1) `assets/user_skill/omni-bot/SKILL.md` 未设置 `disable-model-invocation: true`，而 `.repo_template/skills/omni-bot-api/SKILL.md` 保留该设置且正文端点契约完全同步；(2) 文档完整覆盖 `ROUTE_SPECS` 全部路由（含 `screenshot`、`batch`、`media`、`notifications`、`screen`、`pinch`、`double_tap`、`drag`、`device`），且无任何残留 Bearer Token / 连接码旧表述；(3) 风险开关章节包含「对话确认 → PATCH → GET 回读」完整三步规则。
- [x] [deploy] AC-0003：在真实桌面 Agent 会话中仅挂载 `assets/user_skill/omni-bot/`（零额外安装），从零自动发现同局域网运行 `bridge` 变体的真机 → 读取设备与板状态 → 走通一次 `batch` 组合动作与一次 `/v1/screenshot` 落盘看图闭环并清理临时图片。
- [x] [deploy] AC-0004：同局域网至少 2 台开启电脑控制的设备（或真机 + 同网第二受控实例）并存时，发现脚本一次列齐全部设备并区分设备名与板标识，定向对指定编号设备执行动作不误触另一台。（等价验收口径，用户于 2026-12-11T01:49:51+08:00 确认：无人值守仅一台真机时，以双 mock 顺序探活解析与缓存合并证明多设备区分、以单真机定向 `base_url` batch 证明定向不误触；双真机真实并存补验承接 t0167，不冒充已验，证据见 `evidence/device_verify.json`）

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- AC-0003、AC-0004：依赖真实局域网环境、真机 `bridge` APK 与外部桌面 Agent 端到端交互，不可纯离线自动测试；以发现脚本真实输出、HTTP 审计日志与会话执行记录留证替代，登记于 `progress.md`。其余 AC（含本地 loopback mock HTTP 探活与文档/路由交叉契约）均由自动化单测覆盖（若当前开发机未装 `pwsh`，`find_devices.ps1` 增加静态语法/字段契约校验并在可用环境实跑）。

## 上下文区

- 关联 spec：docs/specs/lan_bridge_fleet_control.md
- 来源：无

### 有意不测

- 不具备命令行执行工具的纯网页聊天窗口：架构前置条件已明确排除，不测。

### 测试策略

- 自动化单测：新增/扩充 Skill 与发现脚本契约测试（`--simulate` 输出 JSON Schema 对齐、本地随机端口 mock `/v1/health` 并发扫描发现测试、用户分发包与仓内 Skill 正文一致性及 `ROUTE_SPECS` 全路由双向核对、旧 Token 词条零残留断言）。
- 真机验证：走通 AC-0003 与 AC-0004 并归档执行证据。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

无

### 风险与回退

- 风险：Windows PowerShell `Invoke-WebRequest` 在旧版 PowerShell 5.1 默认首次运行可能弹安全解析提示（需加 `-UseBasicParsing`）或超时较长；脚本实现须统一使用 `.NET` `HttpClient` / `TcpClient` 并发短超时（如 `450 ms`）以确保 `/24` 254 个地址在 1 秒内扫完且兼容 PowerShell 5.1 与 7+。
- 回退：revert 本提交。

### 依赖与约束

- depends_on：t0151（位于整条技术链 `t0144 -> t0149 -> t0145 -> t0150 -> t0147 -> t0148 -> t0151 -> t0146` 末端，待全部固件、双变体与开放 API 路由定型后一次性锁死完整 Skill 契约）。
- 约束：所有随附发现脚本严禁 import 任何第三方库。

### Finalization 时更新的 blueprint

- `README.md`：更新外部桌面 Agent 挂载 `assets/user_skill/omni-bot/` 的快速指引。
- `docs/guides/open_api.md`：交叉核对发现脚本与多设备操作指引链接一致。
