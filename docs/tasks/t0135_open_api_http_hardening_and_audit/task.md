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
