# Task spec

## 背景

MVP 定版：电脑侧零安装，用户只把一个 Skill 放进其电脑 Agent（带 shell 与看图工具的编程 Agent，如 Claude Code/OpenCode 类），Agent 用系统自带 curl 经 HTTP 操控手机；手机不配模型，Agent 本身是多模态大脑，直接看屏决策、经 ESP32 原子动作执行。多台手机各绑一块板时，Agent 需自动发现全部手机并知道各自绑板，经同一套原子端点逐台操控。现 `.repo_template/skills/omni-bot-api/SKILL.md` 以 Token 鉴权与任务级（依赖手机 VLM）为主路径，不适用；本 task 依赖 t0145 的去鉴权、mDNS 发现与风险开关 API 可控契约，重写 Skill 并附发现脚本。

## 契约区

### 范围

- 重写 Skill 本体（`.repo_template/skills/omni-bot-api/SKILL.md`，随既有 symlink 分发至 `.agents/skills/`）：触发描述覆盖「操作手机/欧宝/找手机」类意图；前置条件只写「同局域网 + 手机已开电脑控制 + curl 与 shell 可用」。
- 附带发现脚本 `find_devices.py`（纯 Python 标准库组播 DNS-SD 查询 `_aiou._tcp`）：Skill 指示 Agent 首次运行时写入 `~/.omni-bot/find_devices.py` 并以系统 python3 执行（macOS 备选系统自带 `dns-sd -B` 的等价用法写明）；脚本输出 JSON 数组，元素含设备名、地址端口、板 MAC 与广播名、`device_id`；附 `--simulate` 自检模式输出固定样例用于契约测试。
- 原子级操控主循环规范：先巡检（health）后动作；元素优先（无截图观测）、页面无结构元素才要截图且**截图落文件再用看图工具打开、禁 base64 文本直读**、临时截图用完删除；每步动作后重新观测验证、坐标不复用旧值；409 忙碌单台退避不影响他台；PATCH 任务级仅附注其存在与手机模型前提，不作默认路径。
- 风险拦截 API 规范：经 `GET/PATCH /v1/settings` 读写 `risk_guard_enabled`；**改关前 Agent 必须在对话中向用户明示后果并获确认**，改后 GET 回读核验并回报；遇手机端停手（密码/支付/删除等）只转述原因请用户本人在机处理，禁止绕行重试。
- 多设备规范：发现结果即舰队清单；按用户点名/「所有手机」选择目标，逐台回报设备名与结果；板绑定信息以发现 TXT 与 health/peripheral 回读交叉为准。
- 错误处理表：发现无设备（同网/开关/AP 隔离排查）、连接拒绝（IP 已变则重跑发现）、400/409/413/429 的处置、VLM 未配不构成阻断的说明（原子路径）。

### 非范围

- MCP Server、电脑端常驻程序、任何安装步骤（明确禁止）。
- 任务级主推流程与手机端 VLM 配置引导（保留端点现状，仅在 Skill 附注）。
- TOFU 配对、连接码、Token 概念（已全部弃用）。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [ ] AC-0001：`find_devices.py` 以 `--simulate` 输出合同样例 JSON（字段与真实发现输出同构）；真实模式在同局域网有 ≥1 台开启电脑控制的手机时，输出含该设备名、地址与绑板 MAC/广播名，字段与 t0145 广播契约一致。
- [ ] [deploy] AC-0002：Agent 按 Skill 从零完成一次真机原子任务：发现手机 → 巡检回读设备与板 → 观测（元素优先）→ 一次点击或输入 → 重新观测验证成功；全程只用 curl 与 Agent 自带看图工具，无电脑端安装动作。
- [ ] AC-0003：Skill 明写风险开关改关流程（对话确认、明示后果、PATCH、GET 回读、结果回报）与停手不绕行规则，且与 t0145 的 PATCH 字段契约一致（字段名、布尔类型、400 行为）。
- [ ] AC-0004：既有 Skill/API 契约测试通过并覆盖新文档关键断言（端点路径、发现字段、风险字段、默认开关语义）；旧鉴权/连接码章节无残留表述。
- [ ] [deploy] AC-0005：两台手机各绑一板同网时，Agent 按 Skill 发现并逐台巡检，回报中正确区分两台设备的板尾缀；对其中一台下发原子动作不影响另一台状态。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- AC-0001：真实组播发现依赖同网设备，以 `--simulate` 合同样例自动测试输出结构，真实发现以 AC-0002/AC-0005 真机替代验证。
- AC-0002：需真机、真板与同网电脑 Agent，不可自动测试；以真机执行记录（发现输出、观测与动作回执）替代验证。
- AC-0005：需两台真机，不可自动测试；以舰队巡检回报留证替代验证。

## 上下文区

- 关联 spec：docs/specs/standalone_voice_assistant.md
- 来源：无

### 有意不测

- 无 shell/无看图工具的纯聊天 Agent：明确不支持，不测降级以外的路径；元素纯文本降级仅在 Skill 中写为可选提示，不作独立 AC。
- Windows 下组播发现差异：脚本标准库路径在 Windows 理论可用，但 MVP 验证平台为 macOS/Linux 电脑 Agent 环境；Windows 差异待实测后补。

### 测试策略

- 合同测试：`find_devices.py --simulate` 输出与 Skill 文档字段表、t0145 TXT 契约三方一致性核对脚本（沿用现有 Skill 契约测试组织，如 `tests/unit` 既有对应文件，实施时登记）。
- 文档静态检查：Skill 不含 Authorization/Token/连接码旧表述，风险章节含确认与回读词条，端点清单与 App 契约核对。
- 真机 [deploy]：AC-0002 单机全链路、AC-0005 双机区分，均留执行记录。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

- macOS `python3` 在未装 CLT 机器上可能触发安装弹窗：`UNVERIFIED-SPIKE`，实施时验证并决定默认手段（优先 `dns-sd` 一行命令，python3 为备选），SKILL.md 按验证结论排序。

### 风险与回退

- 风险：Skill 的原子主循环在无截图 harness 上退化为纯元素模式，复杂自绘页面成功率下降；缓解为元素优先+截图落文件的明确分工与「无看图能力时如实告知用户」的规则。
- 回退：revert 本 commit 恢复旧 Skill（旧 Skill 依赖手机 VLM 与 Token，与 t0145 后的 App 不匹配，回退须连带评估；任务级端点在 App 侧未删，可临时挂旧 Skill 应付手机已配模型场景）。

### 依赖与约束

- depends_on：t0148（链路 t0145→t0147→t0148：去鉴权与发现、全量端点、捏合与新键位全部落地后 Skill 才引用全量契约）。
- 约束：Skill 目录结构随模板仓管理（`.repo_template/skills/`），分发保留 `.agents/skills` symlink；脚本零第三方依赖。

### Finalization 时更新的 blueprint

- `docs/guides/open_api.md`：与 Skill 互引一致性核对（用户入口说明归 t0145，建立链接）—本 task 仅核对无矛盾，具体改写以 t0145 为准。
