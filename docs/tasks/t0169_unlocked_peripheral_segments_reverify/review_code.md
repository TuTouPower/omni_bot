# Task review t0169（reviewer_focus: 代码）

- task：`t0169_unlocked_peripheral_segments_reverify`
- spec：`docs/tasks/t0169_unlocked_peripheral_segments_reverify/task.md`
- diff_anchor：`8fb57e91dcd782fe360ed2bc28d4b98e87c78f6f`
- target：`git diff 8fb57e91dcd782fe360ed2bc28d4b98e87c78f6f`
- round：1
- reviewed_at：2026-12-11T20:42:19+08:00

reviewed_scope: 3540379bd0d8a114

## Findings

### t0169_code_f0001 - AC-0003 未达标仍打勾，TICK 不成立

- 严重度：important
- 锚点：AC-0003
- 位置：`docs/tasks/t0169_unlocked_peripheral_segments_reverify/task.md:31`；`docs/tasks/t0169_unlocked_peripheral_segments_reverify/evidence/device_verify.json:16`
- 问题：AC-0003 要求 listen 转录与 transcript 回读为同句文本一致，实施证据自述未达标（`device_verify.json:17` status「未达标」、`:22` 强停重启后仍 `timed_out` 空转录），即行为未交付；`task.md:31` 标注「未达标偏差打勾」与 `:25` 打勾语义（验证通过后打勾）矛盾。偏差处理本身合法：未达标如实登记、用户 2026-12-11 确认保持遗留、承接方 t0175 已登记，均非隐瞒；但合法的是登记与延期，不是把未达标项标为已验证完成。
- 建议：二选一最小修复——修订 AC-0003 文本明确「未达标时以用户确认偏差登记 t0175 收口」（保留用户确认记录）后再打勾；或撤回打勾保留未完成状态，待 t0175 完成后重验。不得保持「未达标仍打勾」现状。

## 结论

- 本轮新发现：1 条
- 未进表的提示：`src/app/src/main/java/com/obot/app/service/ObotAccessibilityService.kt` 409 行达 400 行建议阈值且本 task 净增 3 行，无硬约束说明，建议后续拆分（不阻断）；残余风险：合法纯黑内容帧（采样点恰全零的纯黑视频帧/黑图等）将被分类为受保护帧回类型化错误，属 spec 明示的 fail-closed 取舍（`capture_scale.kt:61` 注释已披露代价），近黑非零亮度不受影响；既有语义：`ApiScreenshot.SecureFrame` 仅 `riskGuardEnabled` 时回 403、否则 503（`src/app/src/main/java/com/obot/app/api/open_api_controller.kt:859`，不在本 diff），两种情形均零图像字节，证据配置下回 403。
- 总体判断：实现层合规——黑帧分类修复正确（`capture_scale.kt:65` 精确零亮度判定、`ObotAccessibilityService.kt:305` 在计数递增前返回 `SecureBlocked`，与错误码 6 路径 `ObotAccessibilityService.kt:326` 及 `on_demand_capture.kt:106` 的 `lastCaptureSecure`/`lastFrameSecure` 置位一致，`finally` 回收位图 `ObotAccessibilityService.kt:319`）；TestSecureActivity 接线最小（`TestSecureActivity.kt:13` 置位在 `setContentView` 前、Manifest `exported=false`、首页按钮+既有 route 模式）；生产变更仅分类修复，无护栏放宽（200 黑图收紧为类型化错误）。但 AC-0003 打勾不成立，故 FAIL。
- 系统性 follow-up：t0175（已登记 draft bug：手机麦手动收音转录为空），本报告不重复登记。

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。依赖实施侧真机证据 `evidence/device_verify.json:5`（200 JPEG 72704 字节）与 diff 内 `evidence/screenshot_home.jpg`、`evidence/screenshot_home_after_fix.jpg`；reviewer 未重跑真机。
- AC-0002：TICK-VALID，trust_prior。依赖 `evidence/device_verify.json:11`（@编号与文本双定位均 200、旧签名重放 409 `STALE_TARGET`）与 diff 内两张 tap 后截图；reviewer 未重跑真机。
- AC-0003：TICK-VOID，trust_prior。证据自述未达标（`evidence/device_verify.json:17`、`:22` 空转录），用户确认偏差与 t0175 登记使延期透明合法，但验收行为未交付，打勾不成立。
- AC-0004：TICK-VALID，trust_prior。依赖 `evidence/secure_screenshot_response.json`（403 `SCREENSHOT_SECURE_BLOCKED`）与 `evidence/device_verify.json:30`，代码链（FLAG_SECURE→分类→SecureBlocked→类型化 403）经 diff 阅读复验，真机结果未重跑。
- AC-0005：TICK-VALID，trust_prior。依赖 `evidence/device_verify.json:33` 的构建/单测全绿记录（未重跑构建）；生产范围经 diff 复验：仅分类修复，符合修订后 AC（`task.md:33`）。

coverage = 0 / 5

建议合并前人工抽查 trust_prior 项。

verdict: FAIL

## Round 2 (2026-12-11T20:46:30+08:00)

reviewed_scope: f2cc6be112763509

### 前轮 finding 复核

- `t0169_code_f0001`（important）：**已消除**。AC-0003 文本已按 Round 1 建议修订（`docs/tasks/t0169_unlocked_peripheral_segments_reverify/task.md:31`）：在「listen 转录与 transcript 回读同句一致」之后新增第二分支「或如实登记未达标的尝试与排除证据、承接后续修复任务并经用户确认保持遗留（偏差收口，用户确认 2026-12-11，承接 t0175）」。第二分支三要素逐项核对均成立：
    - 如实登记尝试与排除：`docs/tasks/t0169_unlocked_peripheral_segments_reverify/evidence/device_verify.json:17-24` 记 status「未达标（偏差登记，承接 t0175，用户 2026-12-11 确认保持遗留）」及 4 条尝试（AUTO 初始未授权、授权后 AUTO、强制 PHONE、强停重启清状态后干净尝试，均为 `timed_out` 空转录），`:24` 记环境声学非因；`docs/tasks/t0175_phone_mic_asr_empty_transcript/task.md:7` 汇总已排除录音权限、双路由模式、单飞残留、发声时机、环境声学；`docs/tasks/t0169_unlocked_peripheral_segments_reverify/progress.md:35` 三处一致。
    - 承接后续修复任务：`docs/tasks/t0175_phone_mic_asr_empty_transcript/task.md:5-9` 登记现象、影响、根因未定位、测试缺口与排查线索，纵深至 `listen`/`transcript` 双回读口径；其 `progress.md:7,19` 为 draft 且 note 指明承接 t0169 AC-0003 未达项，两文件均已在 diff 内新增。
    - 经用户确认保持遗留：`task.md:31` 括号注记、`evidence/device_verify.json:17`、`progress.md:35` 三处一致记载用户 2026-12-11 确认。真机尝试过程与用户确认本身 reviewer 未重跑（[deploy] 项），故 AC-0003 记 `TICK-VALID，trust_prior`；但文档层三要素在 diff 内可直接核对，且与 Round 1 已确认「偏差处理合法、合法的是登记与延期」一致。修订后打勾对象为「行为一致或偏差收口完成」，第二分支成立，打勾不再与验收文本矛盾。原始转录一致行为仍未达标、仍由 t0175 承接，本轮不宣称其达标。
- 处置表核对（`progress.md:45-48` Round 1 表）：四行均准确。
    - `t0169_code_f0001`「已修」：准确，理由与 `task.md:31` 修订文本一致（见上）。
    - `t0169_test_f0001`「撤回」：事实前提成立。叶子测试确测生产谓词与窗口标志（`src/app/src/test/java/com/obot/app/service/ScreenshotSecureFrameTest.kt:15-28`、`src/testapp/src/test/java/com/obot/testapp/test_secure_activity_test.kt:16-20`），下游既有覆盖确在（`src/app/src/test/java/com/obot/app/service/OnDemandCaptureTest.kt:226` 错误码 6→`SecureBlocked`、`src/app/src/test/java/com/obot/app/api/api_full_surface_test.kt:426-430` `SecureFrame`→403 且零字节），接线正确性有真机 403 证据（`evidence/device_verify.json:30` 与 `evidence/secure_screenshot_response.json`）及代码链（`src/app/src/main/java/com/obot/app/service/ObotAccessibilityService.kt:305-306`）互证。该行属测试轴处置，代码轴仅核事实陈述：与 diff 一致。
    - `t0169_test_f0002`「已修」：准确。`evidence/stale_response.json:1-8` 落盘 409 响应体，error 文案与 `src/app/src/main/java/com/obot/app/api/open_api_controller.kt:931-933` 逐字一致，`evidence/device_verify.json:14` 已指向该文件。
    - `t0169_test_f0003`「已修」：准确。`docs/tasks/t0175_phone_mic_asr_empty_transcript/task.md:9` 改为「复现见 t0169 evidence ac0003_voice（4 条尝试……均为 timed_out 空转录，transcript 回读同样为空）」，与 `evidence/device_verify.json:16-23` 字段名与四条 attempts 一致，并明记验收复验口径「listen 转录非空且与随后 GET /v1/voice/transcript 回读同句一致」。

### Findings

无（本轮新发现 0 条）。

### 结论

- 前轮 finding 复核：`t0169_code_f0001` 已消除（AC-0003 修订后第二分支成立）；处置表四行事实陈述均与 diff 一致。
- 本轮新发现：0 条。
- 未进表的提示：
    - 截图安全帧分类代码与 Round 1 核实锚点逐字一致、未见变更（`src/app/src/main/java/com/obot/app/service/capture_scale.kt:65-66` 精确零亮度判定、`ObotAccessibilityService.kt:305-307` 在计数递增 `:309` 前返回 `SecureBlocked`、`finally` 回收位图 `:319-321`），Round 1 代码正确性结论沿用；本轮增量仅 AC 文本、evidence 补充与 t0175 正文，无生产代码、无新依赖/公开签名变更，安全/契约/性能新面无命中。`stale_response.json` 与端点 409 映射交叉核对一致（见上）。
    - 文件过大提示沿用 Round 1（未变化）：`src/app/src/main/java/com/obot/app/service/ObotAccessibilityService.kt` 409 行达 400 行建议阈值且本 task 净增 3 行，建议后续拆分，不阻断；合法纯黑内容帧被分类为受保护帧属 spec 已披露的 fail-closed 取舍（`capture_scale.kt:61-63` 注释）。
    - 契约区 drift：AC-0003 偏差收口修订为用户确认记录在案的变更（`task.md:31`），截图安全帧修复范围与 AC-0005 口径变更 Round 1 已判合规，本轮无新增未确认变更。
- 总体判断：修订后 AC-0003 打勾成立，处置表属实，生产代码无回归，五条 AC 全为 TICK-VALID 且无未解决 critical / important，本轮 PASS。
- 系统性 follow-up：已有 t0175 承接 AC-0003 原始转录一致行为缺口，无新增建议。

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。依赖 `evidence/device_verify.json:5-9`（200 JPEG 72704 字节）与 diff 内 `evidence/screenshot_home.jpg`、`evidence/screenshot_home_after_fix.jpg`；reviewer 未重跑真机。
- AC-0002：TICK-VALID，trust_prior。依赖 `evidence/device_verify.json:11-14`（双定位均 200、旧签名重放 409 `STALE_TARGET`）与 `evidence/stale_response.json:1-8` 原始响应体（与 `open_api_controller.kt:931-933` 逐字一致）及两张 tap 后截图；真机未重跑。
- AC-0003：TICK-VALID，trust_prior。修订后判据为第二分支偏差收口：`task.md:31` 定义，`evidence/device_verify.json:17-24` 登记 4 条尝试与排除，`docs/tasks/t0175_phone_mic_asr_empty_transcript/task.md:5-9` 承接，用户 2026-12-11 确认三处一致（`task.md:31`、`device_verify.json:17`、`progress.md:35`）；原始转录一致行为仍未达标、由 t0175 承接，不作达标宣称；真机尝试与用户确认无法独立复验。
- AC-0004：TICK-VALID，trust_prior。依赖 `evidence/secure_screenshot_response.json`（403 `SCREENSHOT_SECURE_BLOCKED`）、`evidence/device_verify.json:26-31` 与代码链（`src/testapp/src/main/java/com/obot/testapp/TestSecureActivity.kt:13` 置位→`ObotAccessibilityService.kt:305-306` 分类→类型化 403），真机结果未重跑。
- AC-0005：TICK-VALID，trust_prior。依赖 `evidence/device_verify.json:33-35` 构建/单测全绿记录（未重跑构建）；生产范围经 diff 复验：仅分类修复两文件，符合修订后范围与非范围口径（`task.md:15,19,33`）。

coverage = 0 / 5

建议合并前人工抽查 trust_prior 项。

verdict: PASS
