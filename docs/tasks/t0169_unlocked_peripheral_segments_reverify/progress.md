---
tid: "t0169"
slug: "unlocked_peripheral_segments_reverify"
title: "解锁与外设就绪后截图、物理点击、语音与安全页补验"
kind: "entry"
created_at: "2026-12-11T02:04:21+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0169_unlocked_peripheral_segments_reverify"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "8fb57e91dcd782fe360ed2bc28d4b98e87c78f6f"
spec_source_sha: "8ae448b8b86cccaa43a2fad47d139b0264cdc8cb"
depends_on: "t0164"
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-11T20:11:51+08:00 | promoted: draft -> todo (review_level=full)
- 2026-12-11T20:23+08:00 | AC-0001/0002 实证：截图 200 JPEG 落盘；`tap_element` @编号（表单页）与文本（列表页）双定位均 200 并留状态变化截图，旧签名跨页重放 409 `STALE_TARGET`。API 拉起测试应用触发魅族 AppSwitchWarning 弹窗，点「打开」放行（过程已入 evidence 注记，非绕行）。
- 2026-12-11T20:24+08:00 | AC-0004 发现缺陷并根因修复：安全页（FLAG_SECURE 已置位、窗口 `fl` 含 SECURE）截图返回 200 黑帧而非类型化 403；根因是端点保护判定只认密码框、且本机 OEM 对安全窗口返回黑帧成功不回错误码。修复：`ScreenshotScalePolicy.isAllBlackContent` 内容全黑采样判受保护帧，捕获分类处返回 `SecureBlocked`（端点既有语义回 `SCREENSHOT_SECURE_BLOCKED`），新增 `ScreenshotSecureFrameTest`；修复后安全页 403、正常页 200 回归通过，`:app:testStandaloneDebugUnitTest` 全量通过。
- 2026-12-11T20:40+08:00 | AC-0003 未达标：多轮手动收音（AUTO/PHONE 双模式、重启清状态、立即发声+连播、音量 85~100）均为 timed_out 空转录；权限已授予、录音流有打开记录、应用侧无 ASR 报错日志。用户确认保持遗留，旁支登记 t0175（手机麦/ASR 管线待查），AC-0003 按偏差打勾并注记承接。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-11T20:45:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0169_code_f0001|important|已修|AC-0003 文本修订纳入偏差收口定义（未达标登记+承接 t0175+用户确认保持遗留），打勾语义与验收文本对齐后重审|task.md AC-0003|
|t0169_test_f0001|minor|撤回|叶子层单测已真测谓词与窗口标志，接线无 JVM 切面（服务单例依赖真机），接线正确性由真机 403 证据覆盖；下游 SecureBlocked→403 映射有既有测试|evidence/device_verify.json ac0004_secure_page|
|t0169_test_f0002|minor|已修|补采 stale 重放原始响应体落盘（409 STALE_TARGET），与 403 段粒度一致|evidence/stale_response.json|
|t0169_test_f0003|minor|已修|t0175 线索改为 4 条尝试准确表述并补 listen/transcript 双回读复验口径|docs/tasks/t0175_phone_mic_asr_empty_transcript/task.md|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足（含 AC-0003 偏差收口：手动收音转录为空未达标，登记承接 t0175）
- 测试：`:app:testStandaloneDebugUnitTest` 全量 833 tests 全绿（含新增 ScreenshotSecureFrameTest）；`:testapp:testDebugUnitTest` 20 tests 全绿（含新增 TestSecureActivityTest）；两应用 assembleDebug 成功。
- 黑盒：真机见 [`evidence/device_verify.json`](evidence/device_verify.json)（截图 200 双开、@编号/文本双定位点击与状态截图、旧签名 409 原始响应、安全页 403 `SCREENSHOT_SECURE_BLOCKED` 与正常页 200 回归、语音段多轮空转录排除记录）。
- review：full 双轴 Round 1（code FAIL 仅 AC-0003 打勾语义 1 important → AC 文本修订；test PASS 3 minor）→ Round 2 双 PASS 零新 finding，指纹 `f2cc6be112763509`。
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 四段补验：截图、双定位物理点击、安全页 403 均实证（安全页并修复截图全黑误报 200 的分类缺陷）；语音转录未达标按用户确认保持遗留，承接 t0175。

### 长期文档闭环

- specs_index：`docs/specs/standalone_voice_assistant.md` front matter `tasks` 已补登记 t0169，旁支 draft `t0175` 随本提交登记（`follow_up_tasks`）；`docs/blueprint/testing.md` 已同步结论；无 spike。
