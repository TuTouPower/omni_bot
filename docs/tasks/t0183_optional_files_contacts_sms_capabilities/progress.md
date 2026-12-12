---
tid: "t0183"
slug: "optional_files_contacts_sms_capabilities"
title: "文件、通讯录与短信可选权限能力落地"
kind: "entry"
created_at: "2026-12-12T03:05:07+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0183_optional_files_contacts_sms_capabilities"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "4b33c91dd79341def45b8f5154c52488140a9cfe"
spec_source_sha: "ff5d30e269b1d79c59452d060c96a467d8df2132"
depends_on: "t0180"
conflicts_with: "t0181,t0184"
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-12 | 受控文件根目录：`app/`（App 专属下载目录，免系统权限）与 `public/`（公共下载目录，须所有文件访问）双根，路径规范化后强制根内校验；列表/直读/写 App 目录与公共写入门禁接入统一缺权结构，写公共目录未授予所有文件访问回 `files_all` 缺权（特殊设置页拉起）。
- 2026-12-12 | 通讯录与短信程序化查询：宿主密封结果（Ready/Missing），未授权回统一缺权，授权分页返回；审计不记录正文（既有审计只记方法/路径/状态，查询正文不入日志）。
- 2026-12-12 | 清单补 MANAGE_EXTERNAL_STORAGE、WRITE_EXTERNAL_STORAGE（maxSdk 29）、READ_CONTACTS、READ_SMS；APK 门禁补三项声明与写上限校验；lint 补 telephony 特性声明（READ_SMS 隐含硬件要求）。
- 2026-12-12 | 环境插曲：验证期间设备持续回旧行为，根因定位为 OOM 中断构建残留增量 dex 不一致（APK 字节与新码字符串齐备但运行旧路由）；清 build 目录后干净重建即恢复，真机全路径复验通过。后续任务若设备行为与源码不符先干净重建；同轮多次安装误用主仓默认目录旧 APK 路径亦同型，安装须用绝对路径并以 md5/路由响应双验。
- 2026-12-12 | Round 2 双路 PASS 后顺修三条 minor：通讯录空号码行不计 total/不占名额（补中间空行夹具）、三权限授予态回读与 permissions 列断言；`writeAppFile` 与 `uploadFile` 校验拷贝去重单独立项 t0185 跟进，本批不动主路径。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-12T06:32:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0183_code_f0001|important|已修|files_all 授予态改走 isExternalStorageManager 同源判定，状态视图与拉起短路一致并补运行时用例|src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt|
|t0183_code_f0002|important|已修|列表跳过根外符号链接条目，path 按条目名拼相对路径不回显根外规范路径，宿主用例锁定|src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt listManagedFiles|
|t0183_code_f0003|important|已修|写 App 目录改同目录临时文件落盘后原子重命名，失败只删临时文件不伤存量，符号链接被替换不跟随，宿主用例锁定|src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt writeAppFile|
|t0183_code_f0004|minor|已修|通讯录/短信改游标窗口迭代只保留分页窗口，limit 真正约束驻留行数|src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt queryContacts/querySms|
|t0183_code_f0005|minor|已修|读文件 SecurityException 按根分流：public 根映射 files_all 缺权，app 根映射不可读错误|src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt readManagedFile|
|t0183_code_f0006|minor|已修|listFiles 与查询游标为 null 改回 Failed 类型化 500，不再冒充空数据，宿主用例锁定|src/app/src/main/java/com/obot/app/api/open_api_runtime.kt|
|t0183_code_f0007|minor|已修|列表回执补 total 与 truncated 标记，宿主用例锁定|src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt listManagedFiles|
|t0183_test_f0001|important|已修|通讯录用例补姓名/号码值与号码检索断言，假提供者改按 selection 声明列匹配|src/app/src/test/java/com/obot/app/agent/standalone_agent_host_files_test.kt|
|t0183_test_f0002|important|已修|新三权限授予态回读用例与服务端审计脱敏用例（号码/正文不入审计文件）|src/app/src/test/java/com/obot/app/api/standalone_runtime_permission_test.kt; api_full_surface_test.kt|
|t0183_test_f0003|minor|已修|短信 date_ms 精确断言|src/app/src/test/java/com/obot/app/agent/standalone_agent_host_files_test.kt|
|t0183_test_f0004|minor|已修|分页上限钳制与列表 total/truncated 断言|src/app/src/test/java/com/obot/app/agent/standalone_agent_host_files_test.kt|
|t0183_test_f0005|minor|已修|补 app 根免权分流、公共根授予直读与写后读回组合用例|src/app/src/test/java/com/obot/app/agent/standalone_agent_host_files_test.kt|

### Round 2 (2026-12-12T05:57:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0183_code_f0008|minor|已修|通讯录空号码行不计 total 也不占分页名额，补中间空行夹具与首页两条断言|src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt queryContacts|
|t0183_code_f0009|minor|遗留|校验与拷贝共用段抽取涉及既有 uploadFile 主路径，单独立项收口避免混入本批|t0185|
|t0183_test_f0006|minor|已修|三权限授予态正反值与 permissions 列在运行时状态用例中显式断言|src/app/src/test/java/com/obot/app/api/standalone_runtime_permission_test.kt|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`test_cmd` 全量通过（`pytest tests/unit` 484 passed、Gradle assemble/packageStandaloneRelease 通过且 APK 结构门禁含新增校验、App 单测分片 8 包全量通过、lint 通过、模板契约 416 passed）
- 黑盒：MEIZU 20 干净重建安装后经 adb forward 验证：`/v1/contacts` 与 `/v1/sms` 回 403 统一缺权，`/v1/files/list?path=app` 回 200，穿越路径回 400 `INVALID_PATH`，`POST /v1/files?root=app` 写入并回读字节一致，公共写入未授回 403 `files_all`；确定性回归 `test_testapp.py` 11/11 通过
- review：full 双路 Round 3 均 PASS（Round 1 十二条与 Round 2 三条 minor 均已修或遗留 t0185 并逐条复核）
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 文件受控双根与通讯录/短信查询接入统一按需框架，公共目录写须所有文件访问授权，缺权不以空列表伪装。

### 长期文档闭环

- 在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）：`docs/specs/lan_bridge_fleet_control.md` 已登记 t0183 并新增文件/通讯录/短信条目；`docs/guides/open_api.md`、用户侧 Skill（含模板镜像）与 `docs/blueprint/testing.md` 已同步新端点与结论。
