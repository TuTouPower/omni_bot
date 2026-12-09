# Task spec

## 背景

- 来源：`t0125` 首轮 review 剩余 minor（`t0125_code_f0004/f0008/f0009/f0010/f0011/f0012/f0013`、`t0125_test_f0004/f0005/f0006/f0007/f0008`）。
- 内容：清掉 `t0125` 开放 API 与风险拦截开关交付后遗留的 HTTP 边界、回执诚实性与证据缺口，避免这些 minor 在下游 `t0128` 靶场评测前积累成真实风险。

### code 遗留

- f0004：`GET /v1/observation` 的 `secure_frame` 仅在请求截图时靠中文错误文案反推，`include_screenshot=false`（默认）时受保护窗口恒报 `false`；应接真实 `secureFrameProvider` 并用独立布尔字段。
- f0008：密码框掩码回读把「非空」当「回读一致」，`clear_first=false` 时会提交旧值并给出「回读一致」的不诚实回执；应引入独立的掩码回执状态（允许提交但明确「仅确认非空、未核验内容」）。
- f0009：`callBannerHint` 恒生成「严禁点击来电横幅」，与风险拦截关闭后 `ActionGuardrailState` 的放行不一致；提示词需按 `config.riskGuardEnabled` 分态。
- f0010：`403`/`409` 语义靠 `result.reason.startsWith("已有任务或原子操作")` 的中文文案判断，文案一变即降级为 `400`；应改为类型化错误码或专用异常。
- f0011：新增代码里的死代码与死参数：`import VlmProbeOutcome`、`ApiHttpResponse.base64()` 与 `java.util.Base64`、`StandaloneAgentHost.isAtomicRunning()`、`typeAction()` 读取未解析的 `target` 参数。
- f0012：`DELETE /v1/runtime-logs` 与 `POST /v1/runtime-logs/clear` 超出 AC 的「只读拉取」范围，且不经互斥锁可在任务运行期删除取证数据；应删除端点或在 spec/AC 登记并加二次确认。
- f0013：监听默认 `0.0.0.0` 无接口/来源白名单，端点展示不过滤接口类型（蜂窝 `rmnet` 可能排在 Wi-Fi 前被当作推荐地址）；应收窄绑定面或记录威胁模型决策。
- f0015：风险拦截开关保存失败时界面静默回弹，无失败提示；需补错误提示与状态回滚反馈。
- f0016：accept 连续失败计数不因空闲超时归零，跨时段三次瞬时故障仍会永久停止监听；需在成功/空闲心跳时重置计数。
- f0016_test：补强 accept failure 用例的 running/boundPort 原子发布断言、空闲回归用例的时限余量、原子在途急停分支用例。

### test 遗留

- f0004：`missing wrong and reset tokens are rejected...` 用例名不副实，Token 重置后旧 Token 失效无请求级断言；需用可变 token 重放旧/新 Token。
- f0005：设置页端点展示断言偏弱（只查「已开启/监听」），未断言 `OpenApiEndpoints.display(port)` 的实际地址与端口，也未在 UI 层验证关闭开关停监听与两开关独立。
- f0006：Skill 契约测试是手写片段表，不从服务端路由派生，不校验方法/参数/状态码，且漏了 `/v1/tasks/current`、`/v1/runtime-logs/clear`；需单一事实来源或从路由表派生。
- f0007：HTTP 层 `429` 未覆盖，限流只在纯类上验证；需 `maxRequests=2` 的服务实例断言第 3 个请求 429 与审计 `status=429`。
- f0008：AC-0006 只有叙述性自述，无 curl 响应/任务 JSON/日志截图/adb 记录等可复核证据链；需在 task 目录补脱敏最小证据。

## 契约区

### 范围

- 开放 API HTTP 边界与回执诚实性：`secure_frame` 真实值、掩码回读独立状态、来电横幅提示词分态、403/409 类型化、风险开关保存失败反馈、accept 失败计数重置。
- 删除超出只读范围的日志清空端点（闸门决定）；监听面保持 `0.0.0.0` 并记录威胁模型决策，端点推荐地址过滤非 Wi-Fi 接口（闸门决定）。
- 死代码清理与测试补缺：Token 重置请求级断言、429 限流审计、端点实际地址与双开关独立性、Skill 契约从路由派生、真机证据链。

### 非范围

- 不改开放 API 的只读拉取总体范围、Bearer Token 机制与风险拦截开关的默认开闭语义；不新增需鉴权体系外的新端点。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [ ] AC-0001：`GET /v1/observation` 的 `secure_frame` 来自真实 `secureFrameProvider` 独立布尔字段；`include_screenshot=false`（默认）时受保护窗口如实返回 `true`，不再由中文错误文案反推（服务测试断言两组合）。
- [ ] AC-0002：密码框掩码回读引入独立回执状态；`clear_first=false` 提交旧值时回执明确「仅确认非空、未核验内容」，不再误报回读一致（测试断言三态回执）。
- [ ] AC-0003：`callBannerHint` 按 `config.riskGuardEnabled` 分态：拦截开启时提示严禁点击来电横幅，关闭时与 `ActionGuardrailState` 放行语义一致（提示词测试断言）。
- [ ] AC-0004：403/409 状态由类型化错误码或专用异常产生，不依赖 `reason` 中文前缀匹配；reason 文案变化不把 403/409 降级为 400（测试断言状态码与文案无关）。
- [ ] AC-0005：死代码与死参数清除（无用 import、`ApiHttpResponse.base64()`、`StandaloneAgentHost.isAtomicRunning()`、`typeAction()` 未解析 `target` 等），既有行为测试全量通过。
- [ ] AC-0006：删除 `DELETE /v1/runtime-logs` 与 `POST /v1/runtime-logs/clear` 端点，运行期不再经 HTTP 清空取证数据；Skill 契约与端点清单同步不含该端点（路由测试断言 404 或不注册）。
- [ ] AC-0007：监听仍默认 `0.0.0.0`，威胁模型决策记录入库（`docs/blueprint/decisions/`）可追溯；端点展示的推荐地址过滤蜂窝 `rmnet` 等非 Wi-Fi 接口（测试断言推荐地址选取）。
- [ ] AC-0008：风险拦截开关保存失败时界面给出错误提示并回滚到已保存值，不静默回弹（UI 测试断言提示与值）。
- [ ] AC-0009：accept 连续失败计数在监听成功或空闲心跳时重置，跨时段瞬时故障不再永久停止监听；原子在途急停分支有测试（服务测试断言计数归零与急停）。
- [ ] AC-0010：Token 重置后旧 Token 请求级失效、HTTP 429 限流及审计 `status=429`、设置页端点实际地址与端口及双开关独立启停有断言；Skill 契约测试从服务端路由派生方法/参数/状态码，覆盖 `/v1/tasks/current`（测试断言全量通过）。
- [ ] [deploy] AC-0011：补齐 t0125 开放 API 真机验收的最小证据链（脱敏 curl 响应、任务 JSON、日志截图/adb 记录）归档至本 task 目录并可复核。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- AC-0011：需真机与手动请求，替代验证为脱敏证据归档核对；其余 AC 全部可自动测试。

## 上下文区

- 关联 spec：docs/specs/standalone_voice_assistant.md
- 来源：`t0125_code_f0004`/`f0008`~`f0016`、`t0125_test_f0004`~`f0008`（t0125 首轮 review 剩余 minor）

### 有意不测

- 公网主动攻击面：个人设备 LAN 场景不做渗透测试，以威胁模型决策记录替代。

### 测试策略

- 以本机回环 HTTP 服务实例驱动全部端点断言（状态码、审计行、限流计数）。
- 路由表作为 Skill 契约测试的单一事实来源派生用例。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

无

### 风险与回退

- 风险：删端点影响既有调用方脚本（仓库内用例同步更新）；类型化错误码改动波及全部端点错误路径。
- 回退：端点删除为减量变更，恢复需重注册路由；威胁模型决策文件可独立回滚。

### 依赖与约束

- 与 t0134 改动面重叠（运行日志端点与存储），声明 `conflicts_with` t0134；与 t0140 同触宿主护栏提示词面，声明 `conflicts_with` t0140。
- 闸门决定（2026-12-09 清盘）：删日志清空端点；保持 0.0.0.0 绑定并记录威胁模型、过滤推荐地址。

### Finalization 时更新的 blueprint

- `docs/blueprint/decisions/`：新增开放 API 监听暴露面威胁模型决策记录。
- `docs/blueprint/testing.md`：补充 HTTP 边界与限流测试覆盖条目。
