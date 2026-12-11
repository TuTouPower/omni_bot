# Task review t0169（reviewer_focus: 测试）

- task：`t0169_unlocked_peripheral_segments_reverify`
- spec：`docs/tasks/t0169_unlocked_peripheral_segments_reverify/task.md`
- diff_anchor：`8fb57e91dcd782fe360ed2bc28d4b98e87c78f6f`
- target：`git diff 8fb57e91dcd782fe360ed2bc28d4b98e87c78f6f`
- round：1
- reviewed_at：2026-12-11T20:43:03+08:00

reviewed_scope: 3540379bd0d8a114

## Findings

### t0169_test_f0001 - 新单测只覆盖叶子谓词与窗口标志，未覆盖黑帧分类接线与安全页入口接线

- 严重度：minor
- 锚点：AC-0004、AC-0005
- 位置：`src/app/src/test/java/com/obot/app/service/ScreenshotSecureFrameTest.kt:15-28`、`src/testapp/src/test/java/com/obot/testapp/test_secure_activity_test.kt:16-20`
- 问题：两测试本身非恒真，有效但只到叶子层。`ScreenshotSecureFrameTest` 以真实采样尺寸 96（8×12，见 `capture_scale.kt:38-39`）覆盖全零为真、单字节非零为假、null/空为假，直接调用生产谓词 `ScreenshotScalePolicy.isAllBlackContent`，谓词被改坏即红；`TestSecureActivityTest` 用 Robolectric 真建 `TestSecureActivity` 并断言窗口 `FLAG_SECURE`，删 `TestSecureActivity.kt:13` 的 `addFlags` 即红。但黑帧新链的接线点 `ObotAccessibilityService.kt:305-306`（全黑采样→`SecureBlocked`）无单测触达，Manifest 注册与首页入口/深链（`TestHomeActivity` 的 `btnSecure` 与 `secure` 路由）也无单测；删接线或路由写错时 JVM 门禁仍绿，只能靠真机段发现。既有下游覆盖存在（`OnDemandCaptureTest.kt:226` 错误码 6→`SecureBlocked`、`api_full_surface_test.kt:426-430` `SecureFrame`→403 且零字节），缺的是「黑采样→SecureBlocked」这一新链接线。不阻断：AC-0004 有真机 403 证据与回归 200 截图支撑。
- 建议：补一个服务层接缝测试（全黑内容样本经捕获分类得 `SecureBlocked`），安全页补 Manifest/入口路由冒烟断言；或在处置表中记为已知叶子层覆盖。

### t0169_test_f0002 - AC-0002 的 stale 重放仅一行摘要，无原始响应留证

- 严重度：minor
- 锚点：AC-0002
- 位置：`docs/tasks/t0169_unlocked_peripheral_segments_reverify/evidence/device_verify.json:14`
- 问题：双定位点击有截图互证（reviewer 亲看 `evidence/screenshot_after_at_tap.jpg` 为表单页、`evidence/screenshot_after_text_tap.jpg` 为列表页，状态变化与声称一致），但换页旧签名重放的 409 `STALE_TARGET` 只有 `device_verify.json:14` 一行摘要字段，无原始响应体留证，与 403 段的 `evidence/secure_screenshot_response.json` 留证粒度不一致。代码路径可互证（`open_api_controller.kt:1104-1105` 产 `STALE_TARGET`、`:486-487` 映射 409），声称与代码一致、无矛盾证据，故不判证据不足以支撑打勾，仅记证据粒度弱点。
- 建议：后续部署补验保存原始响应体；本轮按 `trust_prior` 残余接受。

### t0169_test_f0003 - t0175 承接正文指针与 t0169 evidence 不一致，且未明记双回读复验口径

- 严重度：minor
- 锚点：AC-0003
- 位置：`docs/tasks/t0175_phone_mic_asr_empty_transcript/task.md:8-9`、`docs/tasks/t0169_unlocked_peripheral_segments_reverify/evidence/device_verify.json:18-23`
- 问题：t0175 称复现见 `voice_results` 三轮 listen，但 `device_verify.json` 无 `voice_results` 字段，`attempts` 实列 4 条；且所用 TTS 测试句与 listen/transcript 原始响应体均未落 evidence（失败模式本身记录清楚）。t0175 第 8 行只写应补「真机手动收音转录成功用例」，未明记原 AC-0003 的 listen 转录与 transcript 回读同句一致口径，晋升时若只验转录成功可能漏回读一致段。t0175 标题与背景确指同一缺陷、尚为 draft，不阻断本轮。
- 建议：t0175 晋升时 AC 明记双回读一致复验并修正 evidence 指针字段名。

## 结论

- 改测方向复核：无。本轮 diff 无既有测试修改或删除，只有两个新测试类新增，不存在把预期改成实现输出的迁就改测。危险模式扫描（恒真断言、删/反转 expect、注释断言、`.skip`/`.only`/`@Ignore`、静默错误、mock 误用、条件跳过、阈值掩盖）零命中；`assertTrue` 两处分别断言生产谓词与真实窗口标志，非存在性断言。
- 本轮新发现：3 条，均为 minor。
- 未进表的提示：契约区 drift（范围新增截图安全帧分类修复、AC-0005 放宽生产代码口径）在 `task.md` 范围与 `progress.md:34` 根因记录中透明在册，测试轴看新生产逻辑有单测谓词、既有下游单测与真机 403/200 双向证据，链路可信；是否属已确认需求变更由 code 轴判定。独立复跑记录：带 blueprint 指定 `JAVA_HOME` 新鲜执行过滤类 `ScreenshotSecureFrameTest`（3 tests）与 `TestSecureActivityTest`（1 test）全过、0 跳过；全量 `:testapp:assembleDebug` 与 `:testapp:testDebugUnitTest`、`:app:testStandaloneDebugUnitTest` 构建成功（全量任务取缓存结果，XML 汇总 testapp 20 tests、app 833 tests，0 failures/0 errors/0 skipped）。
- 总体判断：截图/点击/安全页证据文件与代码链互证成立，AC-0003 偏差打勾三处记录一致且有用户确认与 t0175 承接（行为本身未达，见下），无假绿与迁就改测，仅 minor 证据粒度与叶子层覆盖问题。
- 系统性 follow-up：AC-0003 承接已有 t0175（`task.py show t0175` 确认 draft 在册）；其余无。

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。亲看 `evidence/screenshot_home.jpg` 为测试应用首页（含安全页入口），独立核算 72704 字节、FFD8…FFD9 与 `device_verify.json:7` 声称一致；HTTP 200 状态本身依赖 evidence 摘要，未在真机复跑。
- AC-0002：TICK-VALID，trust_prior。亲看 `screenshot_after_at_tap.jpg`（表单页）与 `screenshot_after_text_tap.jpg`（列表页）互证双定位导航状态变化；stale 409 仅 `device_verify.json:14` 摘要（见 f0002），代码映射 `open_api_controller.kt:1104-1105`、`:486-487` 互证，真机未复跑。
- AC-0003：TICK-VALID，trust_prior。偏差打勾合法性成立于确认口径而非行为达标：`task.md:31`、`progress.md:35`、`device_verify.json:17-24` 三处一致登记未达标、用户 2026-12-11 确认遗留、4 条尝试已排除权限/双模式/重启/发声时机，t0175 draft 在册承接（`docs/tasks/t0175_phone_mic_asr_empty_transcript/task.md:5-8`）；listen 与 transcript 同句一致本身仍未达标，未作达标宣称。
- AC-0004：TICK-VALID，trust_prior。`evidence/secure_screenshot_response.json` 响应体与声称一致，代码链 `ObotAccessibilityService.kt:305-306`→`standalone_open_api_runtime.kt:338`→`open_api_controller.kt:859-860`（403 `SCREENSHOT_SECURE_BLOCKED`）独立核实，亲看 `evidence/screenshot_home_after_fix.jpg` 正常页回归 200；真机执行段依赖 evidence。
- AC-0005：TICK-VALID，re_verified。独立复跑两新测试类新鲜执行全过（3+1 tests，0 跳过），全量 testapp/app 单测套件构建成功且 XML 汇总 20+833 tests 零失败，diff 中欧宝生产改动仅捕获分类两文件。

coverage = 1 / 5

建议合并前人工抽查 trust_prior 项。

verdict: PASS

## Round 2 (2026-12-11T20:46:04+08:00)

reviewed_scope: f2cc6be112763509

### 前轮 finding 复核

- t0169_test_f0001（minor，处置表记「撤回」）：同意撤回，已消除。处置理由经 diff 核实基本成立：黑帧分类接线点 `completeOnDemandBitmapShot` 为 `ObotAccessibilityService.kt:295` private 方法，依赖真实 Bitmap 编码流水线，无现成 JVM 接缝；谓词 `isAllBlackContent` 与窗口 `FLAG_SECURE` 两叶子测试断言真实（R1 已核）；下游 `SecureBlocked→403` 映射有既有测试 `api_full_surface_test.kt:426-430`（`SecureFrame`→403 `SCREENSHOT_SECURE_BLOCKED` 且零字节）；接线正确性由真机安全页 403 与正常页回归 200 双向证据覆盖。原建议本为 minor 级「补接缝测试或记为已知叶子层覆盖」，撤回处置等价于后者，不构成假绿。
- t0169_test_f0002（minor，处置表记「已修」）：已消除，处置准确。`evidence/stale_response.json:2-6` 保存原始响应体：`http: 409`、`error_code: STALE_TARGET`、错误文案与生产代码 `src/app/src/main/java/com/obot/app/api/open_api_controller.kt:932-933` 逐字一致，409 映射见同文件 `:486`；`device_verify.json:14` 已补 `raw_response` 指针。留证粒度与 403 段一致。
- t0169_test_f0003（minor，处置表记「已修」）：已消除，处置准确。t0175 线索行（`docs/tasks/t0175_phone_mic_asr_empty_transcript/task.md:9`）已改为「4 条尝试」准确表述（AUTO 初始未授权、授权后 AUTO、强制 PHONE、重启清状态，与 `device_verify.json:18-23` 的 4 条 attempts 逐条对应），evidence 指针改为正确字段 `ac0003_voice`，并明记复验口径「listen 转录非空且与随后 `GET /v1/voice/transcript` 回读同句一致（双回读一致才算通过）」，漏回读段风险已关闭。

## Findings

无。本轮 delta（`stale_response.json` 新增、`device_verify.json` 指针行、t0175 措辞、`task.md` AC-0003 偏差收口文本）无测试文件改动，两测试类与 R1 时一字未变；危险模式复扫（恒真断言、删/反转 expect、注释断言、`.skip`/`.only`、静默错误、mock 误用、条件跳过、阈值掩盖）零命中。

## 结论

- 改测方向复核：无。本轮无既有测试修改或删除，不存在把预期改成实现输出的迁就改测；`task.md` 的 AC-0003 文本修订属合同层偏差收口定义变更（用户 2026-12-11 确认），非测试预期改动。
- 本轮新发现：0 条。
- 未进表的提示：`stale_response.json` 的 `http` 字段为响应体外包装标注，与响应体同文件保存、且 409 映射在代码可核，不构成证据缺陷；截图四件亲看与声称一致（首页含安全页入口、表单页、列表页、修复后首页回归），JPEG 字节数与魔数经独立核算与 `device_verify.json` 声称一致（72704/31702/49217/72941 bytes，FFD8…FFD9）。
- 总体判断：前轮 3 条 minor 全部消除或同意撤回，AC-0003 按修订后文本（三处一致登记未达标 4 条尝试与排除证据、承接 t0175、用户确认保持遗留）打勾成立，行为未达标明确在册未冒充达标，无假绿。
- 系统性 follow-up：无（AC-0003 承接已有 t0175）。

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。亲看 `evidence/screenshot_home.jpg` 为测试应用首页（含安全页入口），独立核算 72704 字节、FFD8…FFD9 与 `device_verify.json:7` 声称一致；HTTP 200 状态本身依赖 evidence 摘要，本轮只读未在真机复跑。
- AC-0002：TICK-VALID，trust_prior。亲看 `screenshot_after_at_tap.jpg`（表单页）与 `screenshot_after_text_tap.jpg`（列表页）互证双定位导航状态变化；换页旧签名重放原始响应 `evidence/stale_response.json` 与代码 `open_api_controller.kt:932-933` 文案逐字一致、409 映射 `:486`，真机段未复跑。
- AC-0003：TICK-VALID，trust_prior。按修订文本的偏差收口路径成立：`device_verify.json:17-24` 登记未达标 4 条尝试与权限/双模式/重启/发声时机排除证据，`docs/tasks/t0175_phone_mic_asr_empty_transcript/task.md:9` 承接在册，`task.md:31` 与 `progress.md:35` 三处一致记用户 2026-12-11 确认保持遗留；listen/transcript 同句一致本身仍未达标，未作达标宣称。
- AC-0004：TICK-VALID，trust_prior。`evidence/secure_screenshot_response.json` 为类型化 403 `SCREENSHOT_SECURE_BLOCKED` 响应体，代码链 `ObotAccessibilityService.kt:305-306` 独立核实，亲看 `evidence/screenshot_home_after_fix.jpg` 正常页回归（72941 字节）；真机执行段依赖 evidence。
- AC-0005：TICK-VALID，trust_prior。本轮亲读两新测试断言（生产谓词 `isAllBlackContent` 全零真/单字节假/null 空假、Robolectric 真建活动断言 `FLAG_SECURE`）非恒真且文件与 R1 时未变，执行全绿记录依赖 R1 独立新鲜复跑（两类 3+1 tests 全过、testapp 20 + app 833 tests 零失败），本轮只读未重跑。

coverage = 0 / 5

建议合并前人工抽查 trust_prior 项。

verdict: PASS
