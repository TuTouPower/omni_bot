# Task spec

## 背景

- 来源：t0151 Round3 测试审查 t0151_test_f0010 遗留
- 内容：补媒体宿主路径执行用例——StandaloneAgentHost.uploadMedia 的 IS_PENDING 孤儿清理（拷贝中断/超限删行后列表不可见）、单上传槽并发 BUSY、PNG/WebP/MP4 种类表写入与列表可见性；控制器层映射与 copyMediaBounded 上限已由 t0151 覆盖，本草稿只补宿主 MediaStore 执行面。

## 契约区

### 范围

- 新增宿主层 MediaStore 执行用例：`StandaloneAgentHost.uploadMedia` 的 IS_PENDING 孤儿清理（拷贝中断/超限删行后列表不可见）、单上传槽并发 BUSY、PNG/WebP/MP4 种类表写入与列表可见性。

### 非范围

- 不重复控制器层映射与 `copyMediaBounded` 上限（t0151 已覆盖）。
- 不跑真机相册；不改生产逻辑（暴露缺陷另立 bug 草稿）。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [x] AC-0001：中断/超限上传用例断言 IS_PENDING 行被删且媒体列表不可见该条目。
- [x] AC-0002：并发用例断言首路未完时第二路 `uploadMedia` 回 BUSY 且不写入第二行。
- [x] AC-0003：PNG/WebP/MP4 三类写入后种类表正确且列表可见对应条目。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

全部 AC 可自动测试。

## 上下文区

- 关联 spec：docs/specs/lan_bridge_fleet_control.md
- 来源：t0151 Round 3 测试审查 t0151_test_f0010

### 有意不测

- 真机 MediaStore 厂商差异：以 Robolectric 影子语义替代并登记。

### 测试策略

- Robolectric 宿主 MediaStore 影子/替身用例（`:app:testStandaloneDebugUnitTest` 定向 + 全量回归）。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

无

### 风险与回退

- 风险：影子 MediaStore 语义与真机差异（以行删除/可见性断言收窄）。
- 回退：删除新增用例。

### 依赖与约束

无

### Finalization 时更新的 blueprint

- 无
