# Task review t0168（reviewer_focus: 通用）

- task：`t0168_windows_ps1_verify`
- spec：`docs/tasks/t0168_windows_ps1_verify/task.md`
- diff_anchor：`0515e94a1c47cb76f130ac6992287f336d826362`
- target：`git diff 0515e94a1c47cb76f130ac6992287f336d826362`
- round：1
- reviewed_at：2026-12-11T22:48:55+08:00

reviewed_scope: 5f7c1a696f2f2d68

## Findings

### t0168_gen_f0001 - 回退行与已订正非范围矛盾

- 严重度：minor
- 锚点：文档/配置一致性（不锚 AC，上下文区行）
- 位置：`docs/tasks/t0168_windows_ps1_verify/task.md:68`，对照同文件 `task.md:18`
- 问题：`:18` 已订正为「PS5.1 缺 `System.Net.Http` 加载的一行兼容缺陷在本条根因修复、其余探活逻辑不变」，且 diff 实际已修（`assets/user_skill/obot/scripts/find_devices.ps1:190-192`）；但 `:68` 回退行仍写「脚本缺陷登记另行处理，不在本条改脚本」，与本条实际交付直接矛盾，收尾读者会误判该修复应另行登记。
- 建议：改 `:68` 后半句为与 `:18` 一致的表述（如本条已含该兼容守卫修复），或删去该分句；仅改文档，不动行为。

### t0168_gen_f0002 - stderr 全空声称无持久入库证据

- 严重度：minor
- 锚点：可观测/证据完备性（关联 AC-0002、AC-0003 的 `evidence/device_verify.json:19-22` 声称，非 AC 正文要求）
- 位置：`docs/tasks/t0168_windows_ps1_verify/evidence/device_verify.json:19-22`；入库evidence六个txt仅含stdout加`__EXIT_CODE__`
- 问题：审查时 `.scratch/t0168/guest_out/` 六个 `.err.txt` 均0字节且stdout与入库txt逐字节相同（reviewer已核），但err文件只在gitignore的`.scratch/`，入库证据本身无法证明stderr空，`.scratch/`清理后`device_verify.json`的「stderr empty」即无仓内可查依据。AC正文未要求stderr空、入库stdout解析为纯JSON且设备均探活成功，故不阻断AC。
- 建议：将六个（空）`.err.txt`复制入`evidence/`，或在`device_verify.json`改注「stderr空（以guest_out为准）」并给出文件清单；零字节文件可直接入库。

## 结论

- 本轮新发现：2条（均为minor）
- 未进表的提示：
    - 守卫实现已核：`assets/user_skill/obot/scripts/find_devices.ps1:190-192`三行为条件`Add-Type`块，紧邻唯一使用点`:194`之前，无注释行、无行尾粘连（此前注释粘连解析错误变体已不存在，见`progress.md:33`记录），纯ASCII新增行不引入PS5.1编码新风险，块括号自闭。PS5.1类型未加载时`-as [type]`为假空值触发加载；PS7类型已内置时条件为假跳过加载，对7.x行为零变化。`--simulate`在`:53-60`提前返回、不经守卫，原行为不变。入库ps51/ps7双版本mock/default均探活成功，与「5.1修复、7.x无变化」一致。
    - 范围订正诚实：`task.md:18`非范围行明示仅此兼容缺陷根因修复、探活逻辑不变；diff脚本仅新增该守卫4行（含空行），其余文件为evidence、spec任务清单（`docs/specs/lan_bridge_fleet_control.md`+t0168）、`docs/blueprint/testing.md`结论句与task状态，无无关改动。AC-0002子网措辞由基准`/32`改为`127.0.0.0/24`（契约区drift）：脚本`find_devices.ps1:63-65`只取前三段、丢弃掩码，`/32`与`/24`探活集等价，runner实参`-Subnet 127.0.0.0/24`与新措辞一致，判为措辞对齐非AC弱化，不另出finding。
    - 证据已独立回读：六段入库txt去`__EXIT_CODE__`后均可解析为JSON数组、退出码均为0、每元素恰九字段；simulate双版本各2样例、mock双版本各单元素`MockBench-0168`且`base_url`为回环8765、default双版本各列齐同两台真机（device_name/device_id/base_url逐台一致可区分）。reviewer另跑`pytest tests/unit/test_user_skill_contract.py -q`结果5passed。evidence内无token/password/api_key等secret模式命中，device_id与局域网IP为发现输出本身，非凭据。
    - AC执行本体（guest内双版本实跑、真机在线）reviewer未重跑VM（本轮只读边界），依赖入库输出加`.scratch`runner/guest_out互证，故下行全标`trust_prior`。
- 总体判断：守卫最小正确、六段证据真实支撑三条AC、范围订正诚实，仅两条minor文档/证据持久性问题，PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。入库`evidence/simulate_ps51.txt`与`evidence/simulate_ps7.txt`均退出0、各2元素九字段同构，且与guest_out stdout逐字节一致、对应err为0字节；实跑本身依赖实施侧guest输出。
- AC-0002：TICK-VALID，trust_prior。入库`evidence/mock_ps51.txt`与`evidence/mock_ps7.txt`均退出0、各单元素`MockBench-0168`九字段齐全（`base_url`回环8765）；回环子网与mock绑定的runner/mock脚本及实跑依赖实施侧`.scratch`留存互证。
- AC-0003：TICK-VALID，trust_prior。入库`evidence/default_ps51.txt`与`evidence/default_ps7.txt`均退出0、各列齐同两台真机且name/id/url逐台可区分；真机在线与默认网段推导实跑为[deploy]态，依赖实施侧guest输出。

coverage = 0 / 3

建议合并前人工抽查 trust_prior 项

verdict: PASS

## Round 2 (2026-12-11T22:50:59+08:00)

reviewed_scope: 9e67469d261288fa

## Findings

- 本轮新发现：0 条。

## 结论

- 前轮 finding 复核：
    - `t0168_gen_f0001`：已消除。`docs/tasks/t0168_windows_ps1_verify/task.md:68` 已改为「脚本兼容缺陷已在本条根因修复（见范围），回退为还原该守卫行」，与同文件 `task.md:18` 非范围订正及 `assets/user_skill/obot/scripts/find_devices.ps1:190-192` 守卫 diff 一致；`progress.md:44` Round 1 处置行记已修，与正文实测一致。
    - `t0168_gen_f0002`：已消除。`docs/tasks/t0168_windows_ps1_verify/evidence/` 现含六个 `.err.txt`（`simulate/mock/default` × `ps51/ps7`），逐个核验均为 0 字节且全部出现在相对锚点的 diff 中；`docs/tasks/t0168_windows_ps1_verify/evidence/device_verify.json:19-22` 四段 stderr empty 声称现均有对应入库空文件支撑（simulate 两段空文件亦在列，`device_verify.json:17-18` 未声称 stderr）；`progress.md:45` Round 1 处置行记已修，与文件实测一致。
- 本轮新发现：0 条
- 未进表的提示：修复增量仅 `task.md:68` 回退行、六个空 `.err.txt` 与 `progress.md` 处置行；相对锚点整体 diff 文件清单与 Round 1 范围一致（守卫、testing/spec 登记、evidence、`task.md`/`progress.md`），无新代码文件或新行为，未见修复引入新问题。guest 内双版本实跑未重跑（只读边界），维持 `trust_prior`。
- 总体判断：两条 minor 均真修，本轮无新发现，PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。入库`evidence/simulate_ps51.txt`与`evidence/simulate_ps7.txt`退出0、九字段同构且对应`.err.txt`均为0字节；实跑依赖实施侧guest输出。
- AC-0002：TICK-VALID，trust_prior。入库`evidence/mock_ps51.txt`与`evidence/mock_ps7.txt`退出0、单元素`MockBench-0168`九字段齐全且对应`.err.txt`均为0字节，支撑`device_verify.json:19-20`声称；实跑依赖实施侧留存。
- AC-0003：TICK-VALID，trust_prior。入库`evidence/default_ps51.txt`与`evidence/default_ps7.txt`退出0、同两台真机逐台可区分且对应`.err.txt`均为0字节，支撑`device_verify.json:21-22`声称；[deploy]实跑依赖实施侧guest输出。

coverage = 0 / 3

建议合并前人工抽查 trust_prior 项

verdict: PASS
