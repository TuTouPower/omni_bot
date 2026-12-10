# Task review t0146（reviewer_focus: 通用）

- task：`t0146_zero_install_atomic_skill`
- spec：`docs/tasks/t0146_zero_install_atomic_skill/task.md`
- diff_anchor：`11c1d33c3b96747aa3a7893c32976326cf54d9dc`
- target：`git diff 11c1d33c3b96747aa3a7893c32976326cf54d9dc`
- round：1
- reviewed_at：2026-12-11T01:40:44+08:00

## Round 1 (2026-12-11T01:40:44+08:00)

reviewed_scope: 50b2662932087037

## Findings

### t0146_gen_f0001 - AC-0004 打勾不成立：并存两设备发现与定向不误触无真机证据，替代口径未经独立确认留证

- 严重度：important
- 锚点：AC-0004
- 位置：`docs/tasks/t0146_zero_install_atomic_skill/task.md:40`；`docs/tasks/t0146_zero_install_atomic_skill/evidence/device_verify.json:37-40`；`tests/unit/test_user_skill_contract.py:100-137`
- 问题：AC-0004 字面要求同网段至少 2 台设备并存时一次列齐并区分、定向动作不误触另一台。证据自认 `status: pass_with_registered_deviation`、无人值守仅一台真机（`device_verify.json:38-39`）；双设备区分仅为同端口顺序两轮单 mock 解析加缓存合并（测试注释与循环见 `test_user_skill_contract.py:100-104,112-137`，从未在一次运行输出两台设备），定向仅单真机向其发现的 `base_url` 发 batch，不存在「另一台」可误触。`task.md:40` 末尾偏差登记后缀与打勾同在本次 diff 内由实施侧写入，仓库内无独立的用户确认记录，`docs/tasks/t0167_two_device_fleet_reverify/task.md:5` 的「Gate 1 授权适配」亦为实施方在同一交付内自述，不能自证。t0167 仍为 draft、未执行。顺序 mock 加缓存键合并不能证明并发列齐与跨机定向隔离，该打勾证据不足。
- 建议：撤回 AC-0004 打勾；待 t0167 双真机（或真机加同网第二受控实例）一次发现列齐加定向 batch 留证后重勾。或取得用户对等价替代口径的确认并留独立记录后，将 AC 文本正式改为替代验收口径，不得以顺序 mock 冒充并存证明。

### t0146_gen_f0002 - find_devices.ps1 真实发现 0/1 台时输出非 JSON 数组

- 严重度：important
- 锚点：AC-0001（探活输出字段结构一致的合法 JSON 数组）；契约区范围「输出严格同构的 JSON 数组」
- 位置：`assets/user_skill/omni-bot/scripts/find_devices.ps1:241`、`assets/user_skill/omni-bot/scripts/find_devices.ps1:244`
- 问题：最终输出用管道形式 `@($devices) | ConvertTo-Json`。PowerShell 管道会枚举数组元素，`ConvertTo-Json` 仅在多个管道对象时生成数组，单个对象输出裸对象、零个对象无数组输出。Windows 用户最常见的发现恰好 1 台手机时 stdout 为单个设备对象而非数组，0 台时不输出 `[]`，与 py/sh 恒为 JSON 数组的契约不一致，下游按数组解析即失败；缓存写入第 241 行同为管道形式，单条缓存同样落裸对象。`--simulate` 的两元素样例因多对象才成数组，掩盖了真实发现的单台情形。
- 建议：三处转换改用 `ConvertTo-Json -InputObject @($devices)` 等显式输入形式（禁用 `-AsArray` 以兼容 PowerShell 5.1），并在可用 Windows 环境补单设备、零设备输出为数组的实跑回归。

### t0146_gen_f0003 - ps1 从未实跑：条件跳过加 token 静态检查撑不起 AC-0001 的 ps1 分支

- 严重度：important
- 锚点：AC-0001
- 位置：`tests/unit/test_user_skill_contract.py:46-56`；`docs/tasks/t0146_zero_install_atomic_skill/progress.md:32`
- 问题：`test_ps1_static_contract_without_pwsh` 仅在 `shutil.which("pwsh")` 时才执行实跑断言（第 52-56 行条件跳过），其余仅断言 token 出现与两个禁用词不存在（第 48-51 行）；本机无 pwsh（已核查 `command -v pwsh` 无结果），token 存在既不证明 PowerShell 语法可解析，也不证明 simulate 或探活输出。`progress.md:32` 却自述「三者 `--simulate` 输出九字段同构 JSON」，证据文件亦只记 ps1 静态契约（`device_verify.json:42`），仓库内无任何 Windows 实跑留证。契约区可测试性声明批准的替代路径是「静态语法/字段契约校验并在可用环境实跑」，实际落地只有 token 检查、语法校验与可用环境实跑均缺席。f0002 的单台输出缺陷正因此漏检。
- 建议：在 Windows PowerShell 5.1 与 7+ 环境实跑 ps1 的 `--simulate` 与单设备 mock 探活并留证；在无 pwsh 的 CI 至少增加真实语法解析门禁（如 `System.Management.Automation.Language.Parser` 解析），不得以 token 存在冒充语法校验。实跑完成前 AC-0001 的 ps1 相关打勾无支撑。

### t0146_gen_f0004 - find_devices.py 双通道合并过滤假值，busy 状态陈旧不刷新

- 严重度：minor
- 锚点：行为缺陷：mDNS 先得 `busy=true`、随后探活得 `busy=false` 时，合并结果与缓存仍显示 busy
- 位置：`assets/user_skill/omni-bot/scripts/find_devices.py:154-158`
- 问题：合并时 `v not in ("", False)` 把合法的假值 `busy=false` 一并过滤，后到探活的较新状态无法覆盖先到的 mDNS 状态，双通道输出与写入缓存的 busy 可能与设备当前状态相反。
- 建议：仅过滤空字符串字段，`busy` 按后到值覆盖；或按字段显式做 last-writer-wins（空串除外）。

### t0146_gen_f0005 - 风险开关三步测试只查 token 存在，不查对话确认与顺序

- 严重度：minor
- 锚点：AC-0002 第 (3) 项测试可信度（当前文档本体满足，见结论复验）
- 位置：`tests/unit/test_user_skill_contract.py:185-187`
- 问题：测试仅断言 `risk_guard_enabled`、`PATCH /v1/settings`、`GET /v1/settings` 三个 token 在文档中出现。若删去第 258 行「在对话中明示后果并获得明确同意」这一确认步而保留表格中的 PATCH/GET 行，测试仍全绿，AC-0002(3) 的对话确认要求可无声 regress。
- 建议：断言确认语义与三步同段落/顺序，例如风险章节内「明确同意」出现于 PATCH 之前、GET 回读确认出现于 PATCH 之后。

### t0146_gen_f0006 - find_devices.py 探活响应无总时限与体积上限，慢速滴流主机可挂住整个发现

- 严重度：minor
- 锚点：行为缺陷：同网段存在缓慢滴流返回大体积响应的主机时，py 脚本永不输出（sh 的 `curl -m` 与 ps1 的 `HttpClient.Timeout` 均为总时限）
- 位置：`assets/user_skill/omni-bot/scripts/find_devices.py:101-112`、`assets/user_skill/omni-bot/scripts/find_devices.py:161-170`
- 问题：`urlopen` 的 timeout 是单次 socket 读超时而非总时限，`resp.read()` 无体积上限；恶意或故障主机只要以小于超时阈值的间隔持续滴流，线程池 worker 永不返回，后续 `fut.result()` 永久阻塞，期望 450 ms 快速扫完的脚本挂死且无任何输出。
- 建议：为探活设总 deadline 并限制读取体积（例如增量读至上限即放弃该主机），与其他两实现的总超时语义对齐。

## 结论

- 本轮新发现：6 条（important 3、minor 3）
- 未进表的提示：风险区「/24 254 个地址 1 秒内扫完」无计时留证，py 为 mDNS 串行 1.5 秒加 64 线程探活、最坏尾延迟依赖主机响应类型，仅提示不计定级；`assets/user_skill/omni-bot/scripts/find_devices.ps1:187-195` 的 `Probe-Ip` 函数未被调用（死代码），仅提示。
- 总体判断：存在 3 条未解决 important 且 AC-0001、AC-0004 打勾不成立，FAIL。
- 系统性 follow-up：AC-0004 残余已有 t0167（`docs/tasks/t0167_two_device_fleet_reverify/task.md`，draft）；ps1 修复属本 task，若 Windows 实跑环境短期不可用，建议另立 draft「windows_ps1_device_verify：PowerShell 5.1/7+ 双版本 simulate 与单设备探活实跑补验」承接留证。

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。py/sh 的 simulate 同构与 mock 探活静态核对成立，但 ps1 在本机无 pwsh 从未实跑（`tests/unit/test_user_skill_contract.py:52-56` 条件跳过），且 `assets/user_skill/omni-bot/scripts/find_devices.ps1:244` 单设备管道输出裸对象非数组，三脚本探活输出同构无证据支撑（f0002、f0003）。
- AC-0002：TICK-VALID，re_verified。用户与仓内 SKILL 除 `disable-model-invocation: true` 一行外正文 diff 为空，独立枚举 `ROUTE_SPECS` 共 58 个模板与文档逐一对应，两文档均无 Bearer 与连接码残留，风险三步完整见 `assets/user_skill/omni-bot/SKILL.md:258`。
- AC-0003：TICK-VALID，trust_prior。依赖真机证据 `docs/tasks/t0146_zero_install_atomic_skill/evidence/device_verify.json:4-35`：单真机真实发现、`/v1/device` 与 `/v1/peripheral` 状态回读、一次双 wait 步 batch 200、截图落盘看图后删除；静态审查未复跑真机。
- AC-0004：TICK-VOID，trust_prior。依赖实施侧证据自认：`docs/tasks/t0146_zero_install_atomic_skill/evidence/device_verify.json:38-39` 明示仅一台真机、`status` 为登记偏差，顺序双 mock 加单机 batch 不构成至少两台并存一次列齐与定向不误触的证明，t0167 仍为未执行 draft（f0001）。

coverage = 2 / 4
建议合并前人工抽查 trust_prior 项

verdict: FAIL

## Round 2 (2026-12-11T01:46:22+08:00)

reviewed_scope: ca211434c59ded22

## Findings

### t0146_gen_f0007 - 风险三步测试未断言「明确同意」在 PATCH 之前，仅在 GET 之前

- 严重度：minor
- 锚点：AC-0002 第 (3) 项测试可信度残余（文档本体当前满足，`assets/user_skill/omni-bot/SKILL.md:258`）
- 位置：`tests/unit/test_user_skill_contract.py:218-221`
- 问题：测试断言 `明确同意` 位置小于 `get_pos`（PATCH 之后的 GET），未断言其在 PATCH 之前；文档第 258 行句式本身即 `PATCH` token 在前、`明确同意` 在中，把确认语义改写到 PATCH 调用之后、GET 之前时测试仍全绿，AC-0002(3)「对话确认 → PATCH」顺序仍可无声 regress。Round 1 f0005 的核心场景（删确认步）已可检出，此为残余弱化。
- 建议：断言确认短语与 PATCH 的语义邻接（例如 `PATCH /v1/settings` 后紧跟「前必须在对话中」且含「明确同意」），或将确认步位置断言改为相对 PATCH 语义锚点而非 GET。

## 结论

- 前轮 finding 复核：
    - t0146_gen_f0001：撤勾层面已消除，AC 实质仍未满足。`docs/tasks/t0146_zero_install_atomic_skill/task.md:40` AC-0004 已改未打勾并登记偏差，`docs/tasks/t0146_zero_install_atomic_skill/evidence/device_verify.json:38-40` 状态改为 `not_satisfied_carried_by_follow_up`，`docs/tasks/t0146_zero_install_atomic_skill/progress.md:48` 处置为遗留 t0167（draft 存在且范围明确）。同意该处置，但 AC-0004 未打勾按规则记 TICK-VOID，仍阻断 PASS。
    - t0146_gen_f0002：已消除。`assets/user_skill/omni-bot/scripts/find_devices.ps1:30-34` 新增 `ConvertTo-JsonArray`（`-InputObject @($InputItems)` + 空数组 `[]` 守卫），三处调用点 `find_devices.ps1:58`、`find_devices.ps1:237`、`find_devices.ps1:240` 均走该 helper，全文无管道形式 `ConvertTo-Json`；死代码 `Probe-Ip` 已删，仅余被调用的 `Probe-Ips`（`find_devices.ps1:193,212,216`）。
    - t0146_gen_f0003：主要部分已消除，Windows 原生残余同意遗留 t0168。`tests/unit/test_user_skill_contract.py:56-83` 在 pwsh 可用时真实执行 Parser 解析、`-Simulate` 与单设备 mock 探活断言，`pwsh --version` 现为 7.5.3，该分支实际可达；`docs/tasks/t0146_zero_install_atomic_skill/evidence/device_verify.json:42-48` 记录了 portable 实跑。残余为 PowerShell 5.1/.NET Framework 与 `Get-NetRoute`/`Get-NetIPAddress` 默认网段路径（`assets/user_skill/omni-bot/scripts/find_devices.ps1:67-86`，显式子网测试走 `:63-66` 早退分支不可达），t0168 范围精确承接此缺口，处置可接受；spec 可测试性声明批准「可用环境实跑」替代路径，AC-0001 字面分支有支撑。
    - t0146_gen_f0004：已消除。`assets/user_skill/omni-bot/scripts/find_devices.py:176-177` 合并仅过滤空串，`busy=false` 按后到值覆盖。
    - t0146_gen_f0005：基本消除，残余顺序断言弱化见本轮 t0146_gen_f0007（minor）。同段断言见 `tests/unit/test_user_skill_contract.py:215-221`，删确认步可检出。
    - t0146_gen_f0006：已消除。`assets/user_skill/omni-bot/scripts/find_devices.py:102,107-127` 探活设总 deadline、`read1` 增量读与 64KiB 上限，滴流超预算即放弃；全仓脚本无 `socket.gettime` 残留，`find_devices.py:64,108` 均用 `time.monotonic`。
- 本轮新发现：1 条（minor 1，t0146_gen_f0007）；另 AC-0004 实质未满足沿 f0001 遗留计。
- 未进表的提示：`tests/unit/test_user_skill_contract.py:56` 仍为 pwsh 缺席时条件跳过结构，缺 pwsh 环境仍退化为 token 检查；spec 已批准该静态兜底路径且本机 pwsh 7.5.3 实跑已留证，仅提示。
- 总体判断：f0002、f0004、f0006 已真修，f0003 主要部分已修且遗留 t0168 处置可接受，f0005 残余 minor；但 AC-0004 未满足且未打勾记 TICK-VOID，整体 FAIL。
- 系统性 follow-up：t0167、t0168 既有草稿承接 f0001、f0003 残余；t0146_gen_f0007 本 task 内修复。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。ps1 数组 helper 三处调用（`assets/user_skill/omni-bot/scripts/find_devices.ps1:30-34,58,237,240`）消除单台裸对象，`tests/unit/test_user_skill_contract.py:56-83` 在 pwsh 7.5.3 下真实 Parser/simulate/单设备探活断言且本机 pwsh 可用，证据记录见 `docs/tasks/t0146_zero_install_atomic_skill/evidence/device_verify.json:42-48`。
- AC-0002：TICK-VALID，re_verified。独立比对用户与仓内 SKILL 除触发开关外正文一致，ROUTE_SPECS 58 模板全覆盖且无 Bearer/连接码残留，风险三步见 `assets/user_skill/omni-bot/SKILL.md:258`（顺序断言残余弱化见 t0146_gen_f0007，minor）。
- AC-0003：TICK-VALID，trust_prior。依赖真机证据 `docs/tasks/t0146_zero_install_atomic_skill/evidence/device_verify.json:4-35`（真实发现、状态回读、batch 200、截图看图后删除），静态审查未复跑真机。
- AC-0004：TICK-VOID，re_verified。`docs/tasks/t0146_zero_install_atomic_skill/task.md:40` 未打勾且 `docs/tasks/t0146_zero_install_atomic_skill/evidence/device_verify.json:38-40` 自认未满足，未打勾 AC 按规则一律 TICK-VOID（f0001，遗留 t0167）。

coverage = 3 / 4

verdict: FAIL

## Round 3 (2026-12-11T01:52:14+08:00)

reviewed_scope: 14ee5dbbe4c043d6

## Findings

无本轮新 finding。

## 结论

- 前轮 finding 复核：
    - t0146_gen_f0001：已消除（按用户确认的等价口径）。`docs/tasks/t0146_zero_install_atomic_skill/task.md:40` AC-0004 正式改写为等价验收口径并打勾，文本记录用户于 `2026-12-11T01:49:51+08:00` 确认；同一时间戳独立记录见 `docs/tasks/t0146_zero_install_atomic_skill/progress.md:38` 与 `docs/tasks/t0146_zero_install_atomic_skill/evidence/device_verify.json:39`，三处一致。等价口径两部分有静态支撑：双 mock 解析与 py 缓存双存见 `tests/unit/test_user_skill_contract.py:139-164`，单真机定向 `base_url` batch 记录见 `docs/tasks/t0146_zero_install_atomic_skill/evidence/device_verify.json:13,26`；`device_verify.json:40-41` 明示不冒充双真机并存证明、补验承接 t0167。处置「已修（等价口径下）」可接受，字面双真机并存仍为 t0167 范围，不计本 task 未解决 blocker。
    - t0146_gen_f0002：已消除（Round 2 已核，本轮脚本未变）。`assets/user_skill/omni-bot/scripts/find_devices.ps1:30-33,58,237,240` 数组 helper 三处调用仍在。
    - t0146_gen_f0003：主要部分已消除，Windows 原生残余仍由 t0168 承接（Round 2 已核，本轮未变）。`tests/unit/test_user_skill_contract.py:56-83` pwsh 分支真实 Parser/simulate/单设备探活断言可达。
    - t0146_gen_f0004：已消除（Round 2 已核，本轮未变）。
    - t0146_gen_f0005：已消除。风险三步同段顺序加同句确认邻接见 `tests/unit/test_user_skill_contract.py:215-224`，文档本体见 `assets/user_skill/omni-bot/SKILL.md:258`。
    - t0146_gen_f0006：已消除（Round 2 已核，本轮未变）。
    - t0146_gen_f0007：已消除。`tests/unit/test_user_skill_contract.py:221-224` 新增语义邻接断言：取 `PATCH /v1/settings` 起至句号的同句片段，断言含「前必须在对话中」与「明确同意」；确认语义移至 PATCH 调用之后即缺该短语而红，`assets/user_skill/omni-bot/SKILL.md:258` 现句「`PATCH /v1/settings {...}` 前必须在对话中…明确同意」满足。修复可接受。
- 本轮新发现：0 条
- 未进表的提示：无
- 总体判断：f0001 在用户确认改写口径下已修、f0007 已真修，其余前轮处置维持 Round 2 核结论；无未解决 critical/important，全部 AC 打勾成立，PASS。
- 系统性 follow-up：t0167（双真机真实并存补验）、t0168（Windows PowerShell 5.1/7+ 原生实跑补验）既有草稿承接残余。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。ps1 数组 helper 三处调用（`assets/user_skill/omni-bot/scripts/find_devices.ps1:30-33,58,237,240`）、pwsh 真实 Parser/simulate/单设备探活断言（`tests/unit/test_user_skill_contract.py:56-83`）、py/sh simulate 与双载荷探活（`tests/unit/test_user_skill_contract.py:31-44,139-189`）静态核对成立。
- AC-0002：TICK-VALID，re_verified。用户/仓内 SKILL 正文同步、ROUTE_SPECS 全模板覆盖、零 Bearer/连接码残留见 `tests/unit/test_user_skill_contract.py:200-232`，风险三步含同句确认邻接见 `tests/unit/test_user_skill_contract.py:215-224` 与 `assets/user_skill/omni-bot/SKILL.md:258`。
- AC-0003：TICK-VALID，trust_prior。依赖真机证据 `docs/tasks/t0146_zero_install_atomic_skill/evidence/device_verify.json:4-35`（真实发现、状态回读、batch 200、截图看图后删除），静态审查未复跑真机。
- AC-0004：TICK-VALID，trust_prior。等价口径用户确认三处一致（`docs/tasks/t0146_zero_install_atomic_skill/task.md:40`、`docs/tasks/t0146_zero_install_atomic_skill/progress.md:38`、`docs/tasks/t0146_zero_install_atomic_skill/evidence/device_verify.json:39`）；双 mock 区分静态核对见 `tests/unit/test_user_skill_contract.py:139-164`，单真机定向 batch 依赖证据记录 `docs/tasks/t0146_zero_install_atomic_skill/evidence/device_verify.json:13,26,40`，双真机补验承接 t0167 不冒充已验。

coverage = 2 / 4
建议合并前人工抽查 trust_prior 项

verdict: PASS

## Round 4 (2026-12-11T01:59:22+08:00)

reviewed_scope: 35d435edd33da710

## Findings

无本轮新 finding。

## 结论

- 前轮 finding 复核：
    - t0146_gen_f0001：已消除（维持 Round 3 核结论，本轮未变）。`docs/tasks/t0146_zero_install_atomic_skill/task.md:40` AC-0004 等价验收口径打勾仍在，用户确认时间戳 `2026-12-11T01:49:51+08:00` 三处一致（`docs/tasks/t0146_zero_install_atomic_skill/progress.md:38`、`docs/tasks/t0146_zero_install_atomic_skill/evidence/device_verify.json:39`）；双真机真实并存补验仍由 t0167 承接，明示不冒充已验（`docs/tasks/t0146_zero_install_atomic_skill/evidence/device_verify.json:40-41`）。
    - t0146_gen_f0002：已消除（维持 Round 2/3 核结论，本轮脚本未变）。`assets/user_skill/omni-bot/scripts/find_devices.ps1:30-33` 数组 helper 及三处调用 `find_devices.ps1:58,237,240` 仍在，单设备/零设备恒输出 JSON 数组。
    - t0146_gen_f0003：主要部分已消除，Windows 原生残余仍由 t0168 承接（维持 Round 2/3 核结论，本轮未变）。`tests/unit/test_user_skill_contract.py:56-83` pwsh 真实 Parser/simulate/单设备探活断言可达，证据见 `docs/tasks/t0146_zero_install_atomic_skill/evidence/device_verify.json:43-48`。
    - t0146_gen_f0004：已消除（维持 Round 2/3 核结论，本轮未变）。`assets/user_skill/omni-bot/scripts/find_devices.py:176-177` 合并仅过滤空串，`busy=false` 按后到值覆盖。
    - t0146_gen_f0005：已消除（维持 Round 3 核结论，本轮未变）。风险段落同段顺序断言见 `tests/unit/test_user_skill_contract.py:215-220`。
    - t0146_gen_f0006：已消除（维持 Round 2/3 核结论，本轮未变）。`assets/user_skill/omni-bot/scripts/find_devices.py:102,108-127` 总 deadline 与 64KiB 体积上限仍在。
    - t0146_gen_f0007：已消除（维持 Round 3 核结论，本轮未变）。`tests/unit/test_user_skill_contract.py:221-224` 同句语义邻接断言仍在。
    - 本轮范围说明：本轮因 post-review bookkeeping 编辑（`docs/tasks/t0146_zero_install_atomic_skill/progress.md` 收尾报告回填、t0167/t0168 草稿 progress 骨架重写）触发指纹过期；经静态核对，实质交付文件（脚本、SKILL、测试、证据、契约）与 Round 3 核对位点一致，无 substantive 回归。t0167/t0168 均为合法 draft 骨架：`docs/tasks/t0167_two_device_fleet_reverify/progress.md:7` 与 `docs/tasks/t0168_windows_ps1_verify/progress.md:7` 状态为 draft，实施笔记为「无」、Review 处置与收尾报告为待执行模板，`task.py show` 只读核对状态一致。
- 本轮新发现：0 条
- 未进表的提示：无
- 总体判断：前轮全部处置维持，收尾 bookkeeping 编辑未引入实质回归；无未解决 critical/important，全部 AC 打勾成立，PASS。
- 系统性 follow-up：t0167（双真机真实并存补验）、t0168（Windows PowerShell 5.1/7+ 原生实跑补验）既有草稿承接残余。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。ps1 数组 helper 三处调用（`assets/user_skill/omni-bot/scripts/find_devices.ps1:30-33,58,237,240`）、pwsh 真实 Parser/simulate/单设备探活断言（`tests/unit/test_user_skill_contract.py:56-83`）静态核对仍成立，本轮脚本未变。
- AC-0002：TICK-VALID，re_verified。用户/仓内 SKILL 正文同步、ROUTE_SPECS 全模板覆盖、零 Bearer/连接码残留与风险三步（含同句确认邻接）见 `tests/unit/test_user_skill_contract.py:200-232`，静态核对仍成立。
- AC-0003：TICK-VALID，trust_prior。依赖真机证据 `docs/tasks/t0146_zero_install_atomic_skill/evidence/device_verify.json:4-35`（真实发现、状态回读、batch 200、截图看图后删除），静态审查未复跑真机。
- AC-0004：TICK-VALID，trust_prior。等价口径用户确认三处一致（`docs/tasks/t0146_zero_install_atomic_skill/task.md:40`、`docs/tasks/t0146_zero_install_atomic_skill/progress.md:38`、`docs/tasks/t0146_zero_install_atomic_skill/evidence/device_verify.json:39`）；双 mock 区分与缓存合并静态支撑见 `tests/unit/test_user_skill_contract.py:139-164`，单真机定向 batch 依赖证据记录 `docs/tasks/t0146_zero_install_atomic_skill/evidence/device_verify.json:13,26,40`，双真机补验承接 t0167 不冒充已验。

coverage = 2 / 4
建议合并前人工抽查 trust_prior 项

verdict: PASS
