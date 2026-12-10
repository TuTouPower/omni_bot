---
tid: "t0156"
slug: "lan_file_upload"
title: "局域网任意文件上传至手机下载目录"
kind: "entry"
created_at: "2026-12-10T16:31:18+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0156_lan_file_upload"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "dfcf7d0b3af04bbc5e1273ad67f6e6e85daafb74"
spec_source_sha: "aec93e2e1d8f6996eacfeafac56cc6e9f8573f75"
depends_on: "t0151"
conflicts_with: "t0146"
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 实现：POST /v1/files 流式写入 MediaStore.Downloads（Download/、IS_PENDING 两段式），与 /v1/media 共用 BoundedLengthInputStream 透传但独立 256MiB 声明门禁；宿主 copyFileBounded 固定缓冲执法单文件上限、15s 空闲与 10min 总时限，单槽并发（BUSY 409），空体/声明不符/中断/超时均删行不发布；文件名仅接受单名（拒路径/控制字符），未知 MIME 落 application/octet-stream。APK 内置固件资产维持仓库既有生成物口径（本 task 无固件改动）。
- 真机（AC-0004）：PDF/ZIP/无扩展名三类上传回执与 Downloads 列表一致，PDF 回读 SHA-256 一致；同名第二传独立保存为 `t0156_report (1).pdf` 且回执为实际名；60MiB 大文件（超相册 50MiB）上传并回读 SHA 一致；原始 socket 中断上传后无残缺行；慢速占用槽位时第二传 409 BUSY 且 health 200。验后测试文件全部清理。证据见 evidence/device_verify.json。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round N (YYYY-MM-DDThh:mm:ss+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0000_code_f0000|critical/important/minor|已修/遗留/撤回|一句话|文件:行 / tNNNN|

无 finding 时写“Round N 零 finding”。

### Round 1 (2026-12-11T00:50:00+08:00)

code 轴 FAIL（空闲超时被 socket 超时抢先、关停不清理在途上传、AC-0004 未勾选三项 important/一 minor 组）、test 轴 FAIL（媒体/屏幕/批处理覆盖缺口四项 important），均已修复待 Round 2 复核。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0156_code_f0001|important|已修|纯停顿 socket 超时在拷贝层映射 IDLE/TOTAL 并按已流逝时间归类，总时限跨越停顿同口径|`standalone_agent_host.kt`|
|t0156_code_f0002|important|已修|服务端登记在途 socket，stop() 逐个关闭打断阻塞读并触发残留清理|`open_api_http.kt`|
|t0156_code_f0003|important|已修|AC-0004 补勾（deploy 段落符号漏勾修复）并对齐文件管理器可见性口径|`task.md`|
|t0156_code_f0004|minor|已修|Content-Length 改长解析：无效/负值 400、超 2GiB 声明按 413|`open_api_http.kt`|
|t0156_code_f0005|minor|已修|文件名控制字符拒绝扩展至 DEL 与 C1|`standalone_agent_host.kt`|
|t0156_code_f0006|minor|已修|30 秒 socket 放宽仅文件路由，媒体保持既有读超时|`open_api_http.kt`|
|t0156_test_f0001|important|已修|宿主 MediaStore roundtrip/孤儿清理/BUSY 执行用例（假提供者）+ 控制器映射|`file_upload_media_store_test.kt`|
|t0156_test_f0002|important|已修|wakeDecision 矩阵 + keep_awake 持久化往返|`screen_media_host_test.kt`|
|t0156_test_f0003|important|已修|batch 风险与急停短路、resetStop 序列、步间停态模拟|`api_full_surface_test.kt`|
|t0156_test_f0004|minor|已修|expect/BUSY/tap_element 执行计数断言补齐|`api_full_surface_test.kt`|

### Round 2 (2026-12-11T01:10:00+08:00)

code 轴 FAIL（空闲时限声明与 socket 超时不一致 important f0007、socket 登记时点 minor f0008），test 轴 PASS（2 minor）。均已修复待 Round 3 复核：socket 读超时与空闲时限对齐 15s 且异常按流逝归类、登记移至 accept 时、SocketTimeout 归类与停服断连及宿主校验/同名用例补齐。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0156_code_f0007|important|已修|文件路由 socket 超时降至 15s 与空闲时限对齐，停顿在声明时限内归类终止|`open_api_http.kt`|
|t0156_code_f0008|minor|已修|在途 socket 于 accept 时登记，stop 快照覆盖排队连接|`open_api_http.kt`|
|t0156_test_f0006|minor|已修|SocketTimeout 归类 fake-clock 用例、停服断连 socket 用例、宿主声明/文件名校验与同名唯一化用例补齐|`file_upload_host_test.kt`、`open_api_server_test.kt`、`file_upload_media_store_test.kt`|
|t0156_test_f0007|minor|已修|MediaStore 用例命名与死 helper/未用变量清理|`file_upload_media_store_test.kt`|

### Round 3 (2026-12-11T01:15:00+08:00)

code/test 双审均 PASS（test 残留 f0008 停服断言偏弱、f0009 短读/更新失败分支、f0010 未用导入三条 minor 已修复待 Round 4 终核）。全量门禁期间另见 OpenApiServerTest 既有审计竞态与端口重绑用例各一次负载 flaky，隔离复跑均绿。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0156_test_f0008|minor|已修|停服断连用例改 latch 同步进入拷贝并以 EOF/异常区分读超时|`open_api_server_test.kt`|
|t0156_test_f0009|minor|已修|宿主干净短读与发布确认失败行清理用例（假提供者 failUpdates）补齐|`file_upload_media_store_test.kt`|
|t0156_test_f0010|minor|已修|删除未用导入与残留变量|`file_upload_media_store_test.kt`|

### Round 4 (2026-12-11T01:25:00+08:00)

code/test 双审均 PASS。code 新增 minor f0009（stop 快照至关池间隙残余窗口）已修复待 Round 5 终核：关池后二次快照关余并清登记。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0156_code_f0009|minor|已修|stop 关池后二次快照关闭残余在途 socket 并清登记|`open_api_http.kt`|

### Round 5 (2026-12-11T01:30:00+08:00)

code/test 双审均 PASS，零新 finding。Round 1–4 全部 finding 已消除闭环。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：全量门禁最终代码复跑 exit 0：Python 476 passed；双变体 JVM 单测零失败（含新增文件上传控制器/宿主/时限用例）；lint、双变体 assemble 与 packageBridgeRelease、模板 contract 416 passed/1 skipped 通过。
- 黑盒：真机上传 PDF/ZIP/无扩展名/60MiB 大文件回读 SHA 一致且系统下载可见；中断无残缺、并发第二传 409 且 health 可达；验后测试文件清理。证据见 `evidence/device_verify.json`。
- review：五轮双审 PASS（Round 1 code/test 双 FAIL 与 Round 2 code 残留 important 全部修复闭环；Round 5 双 PASS 零新 finding）。
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 新增 POST /v1/files 公共下载写入面：声明长度门禁、流式分块、独立限额与时限、单槽并发、失败删行，用户文件保留于 Download/。
- 真机四类文件与中断/并发场景实证；既有 JSON 与媒体路由回归由全量门禁覆盖。
- 遗留：无。

### 长期文档闭环

在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）；无长期 spec 变更时写 `- specs_index: not_applicable: 具体原因`。正式 spike 须有 report、现存 finding、采纳结论、后续 tid 或无需后续理由；finish 会检查这些引用。
