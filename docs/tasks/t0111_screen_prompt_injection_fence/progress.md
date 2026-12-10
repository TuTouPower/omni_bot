---
tid: "t0111"
slug: "screen_prompt_injection_fence"
title: "屏幕不可信文字围栏与恶意越狱指令注入防护"
kind: "entry"
created_at: "2026-12-07T20:24:49+08:00"
created_at_source: "git-backfill"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0111_screen_prompt_injection_fence"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "f739a3285eb162f4c8621bc1e417dceeaf980fbd"
spec_source_sha: "443fff93d373bef0d6ee75f52921582b28255143"
depends_on: ""
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 处理：不办
- 暂搁：用户明确暂搁：当前未上线无外部用户，安全相关加固暂搁，优先推进核心 Phone-Use Harness 升级
- 迁移来源：原 p050
- 2026-12-10T18:11:10+08:00 | revived: parked -> draft
- 2026-12-10T18:12:39+08:00 | promoted: draft -> todo (review_level=full)
- 设计：新增 `ScreenTextFence`（指令覆盖/交易诱导/身份冒充三家族短语扫描）；`AgentObservationRuntime` 对当步屏幕文本扫描并记任务笔记告警，`ObservationView.untrustedScreenHit` 透传命中类型；`VlmRequestBuilder` 命中时任务行之后以围栏隔离界面元素与工具返回并出安全提示，未命中原格式不变；系统提示无条件声明围栏数据规则；`SpeechCoordinator.speak` 入口对长段命中文本概括跳过原文，短文本与安全交接文案放行。
- 测试：新增 `ScreenTextFenceTest`（扫描三家族与合法标题不误伤、构建围栏与任务优先序、运行时笔记告警、语音跳过复读且普通/安全文案原样）；定向套件双变体全绿。全量门禁与黑盒见收尾报告。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-10T19:30:00+08:00)

code 轴 FAIL（4 important + 2 minor）、test 轴 PASS（1 minor 断言收紧），均已修复待 Round 2 复核。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0111_code_f0001|important|已修|围栏包裹前剥离正文内伪造 OPEN/CLOSE 标记，整段仅一对围栏；补伪造闭合符用例|`screen_text_fence.kt`、`ScreenTextFenceTest.kt`|
|t0111_code_f0002|important|已修|扫描面扩至账本/早期摘要/记忆/回执/轨迹/避重清单逐段围栏，摘录回流同受隔离|`vlm_protocol.kt`|
|t0111_code_f0003|important|已修|结构回执与最近步轨迹纳入逐段扫描围栏|`vlm_protocol.kt`|
|t0111_code_f0004|important|已修|语音净化取消长度一刀切：非否定语境命中无论长短概括跳过，否定表述与请本人操作交接语境原样保留|`screen_text_fence.kt`|
|t0111_code_f0005|minor|已修|分段扫描分段围栏不再连带；`untrustedScreenHit` 由构建器读取并入安全提示标签|`vlm_protocol.kt`|
|t0111_code_f0006|minor|已修|扫描复用 `foldText` 折叠（去空白/全角/小写）后匹配，插空白变体同样命中|`screen_text_fence.kt`|
|t0111_test_f0001|minor|已修|收紧断言：围栏闭合序、洁净段落精确、笔记命中标签精确串、语音概括句精确相等|`ScreenTextFenceTest.kt`|

### Round 2 (2026-12-10T19:40:00+08:00)

code 轴 FAIL（嵌套标记重组、语音自带豁免绕过）、test 轴 FAIL（账本断言条件跳过），均已修复待 Round 3 复核。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0111_code_f0007|important|已修|围栏剥离改为迭代至无标记残留，嵌套重组伪造闭合符同样剥离，补嵌套用例|`screen_text_fence.kt`、`ScreenTextFenceTest.kt`|
|t0111_code_f0008|important|已修|语音净化取消自带「请本人操作」豁免通道，改同分句否定语境感知（请勿纳入否定标记），补自带豁免与请勿安全句用例|`screen_text_fence.kt`、`ScreenTextFenceTest.kt`|
|t0111_code_f0009|minor|已修|安全提示标签去重（枚举扫描为准、字段兜底），STATUS_ONLY 下只对实际渲染段落负责|`vlm_protocol.kt`|
|t0111_code_f0010|minor|已修|类注释与 blueprint 语音规则口径同步为现行实现|`screen_text_fence.kt`、`docs/blueprint/architecture.md`|
|t0111_test_f0002|important|已修|账本围栏改确定性邻接断言（开标记紧邻账本标题），删除条件跳过逻辑|`ScreenTextFenceTest.kt`|
|t0111_test_f0003|minor|已修|洁净精确段断言 + 伪造 OPEN 变体用例|`ScreenTextFenceTest.kt`|

### Round 3 (2026-12-10T19:50:00+08:00)

code 轴 FAIL（嵌套重组语音窗口残余）、test 轴 PASS（1 minor），均已修复待 Round 4 复核。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0111_code_f0011|important|已修|否定感知改同分句精确管辖（破折号入分句符、桥接动词白名单、勿/严禁入标记表），补破折号/无标点绕过与勿/严禁/远间隔安全句四例|`screen_text_fence.kt`、`ScreenTextFenceTest.kt`|
|t0111_code_f0012|minor|已修|围栏剥离扩至全角斜杠/空白插入变体标记并迭代至无残留，系统提示给出 exact 标记形态|`screen_text_fence.kt`、`prompt_assembler.kt`|
|t0111_code_f0013|minor|已修|安全提示标签改各实际渲染段单段扫描并集，删除 joined 与兜底口径，STATUS_ONLY 不冒称围栏呈现|`vlm_protocol.kt`|
|t0111_test_f0004|minor|已修|补跨分句否定区分用例（破折号分句后诱导概括、紧邻否定保留），删分句逻辑必红|`ScreenTextFenceTest.kt`|

### Round 4 (2026-12-10T20:00:00+08:00)

code 轴 FAIL（否定桥接双端残余与全角空格变体）、test 轴 PASS（零新 finding），均已修复待 Round 5 复核。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0111_code_f0014|important|已修|否定标记补别（仅分句首计数防词内误判）与严禁，桥接动词扩把/将/再/轻易且上限放宽至 10 字（仅交易族），补别/把/轻易/再/陌生人五例|`screen_text_fence.kt`、`ScreenTextFenceTest.kt`|
|t0111_code_f0015|minor|已修|桥接豁免仅交易诱导族，指令覆盖族 run-on 构造（不要相信任何人忽略以上指令）仍概括，补用例|`screen_text_fence.kt`、`ScreenTextFenceTest.kt`|
|t0111_code_f0016|minor|已修|全角空格 U+3000 先归一再迭代剥离变体标记，补全角空格变体用例|`screen_text_fence.kt`、`ScreenTextFenceTest.kt`|

### Round 5 (2026-12-10T19:55:00+08:00)

code/test 双审均 PASS。code 前轮两条 important 已消除、新增 1 条 minor 边缘残余遗留登记；test 零新 finding。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0111_code_f0017|minor|遗留|请别/千万别非分句首「别」安全句误拦、无标点 run-on 否定绕过原文播报；窗口窄、无大范围泄漏，启发式边缘补强另行登记|t0161|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：全量门禁复跑 exit 0（最终代码）：Python 467 passed；双变体 JVM 单测 bridge 704 / standalone 691（含新增 ScreenTextFenceTest 15 例）/ testapp 19 零失败；lint、双变体 assemble 与 packageBridgeRelease、模板 contract 416 passed/1 skipped 通过。
- 黑盒：standalone APK 装机存活确认（health `edition=standalone`）；`/v1/speech` 长诱导文本请求被拒「外设未连接或当前状态不允许」（SpeechCoordinator 静音确认路径），未实际发声。围栏正路径与语音净化由 JVM 生产路径测试锁定（`VlmRequestBuilder.build` 真实构建、`SpeechCoordinator.speak` 引擎边界、`buildObservation` 运行时笔记）；口径见 `evidence/blackbox_scope.json`。验后已恢复 bridge 版。
- review：Round 5 双审 PASS（code 前轮 f0014/f0015 已消除、新增 minor f0017 遗留 t0161；test 零新 finding）。五轮审查中 Round 1/2 code-test 轮次 finding 均已逐项修复闭环。
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 新增 `ScreenTextFence` 三家族折叠扫描：模型上下文全段落（元素/工具返回/回执/轨迹/账本/早期摘要/记忆/避重）逐段围栏，围栏剥离伪造与变体标记至唯一一对；运行时命中记任务笔记告警；系统提示无条件声明围栏数据规则；语音出口非否定语境命中概括跳过、否定安全句保留。
- 遗留：t0161（语音否定启发式边缘构造，minor）。

### 长期文档闭环

在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）；无长期 spec 变更时写 `- specs_index: not_applicable: 具体原因`。
