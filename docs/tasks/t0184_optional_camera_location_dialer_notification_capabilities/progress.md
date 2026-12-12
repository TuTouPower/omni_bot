---
tid: "t0184"
slug: "optional_camera_location_dialer_notification_capabilities"
title: "相机、定位、拨号与通知读取可选权限能力落地"
kind: "entry"
created_at: "2026-12-12T03:05:07+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0184_optional_camera_location_dialer_notification_capabilities"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "e2d36f515111589be3c233b2ac135e93e8d186a2"
spec_source_sha: "ff5d30e269b1d79c59452d060c96a467d8df2132"
depends_on: "t0180,t0183"
conflicts_with: "t0181"
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-12 | 相机拍照：无预览 Camera2 静默捕获（哑纹理会话 + ImageReader 单帧）落盘 App 专属下载目录，回相对路径凭文件直读取回；未授相机回统一缺权结构，捕获失败类型化错误。
- 2026-12-12 | 单次定位：精确定位优先融合、粗略回退网络，10 秒无修复回不可用；系统定位未开先于取数返回不可用；测试接缝为取数器注入，权限/服务门禁均为生产逻辑。
- 2026-12-12 | 直接拨号：号码先校验后判权，未授回缺权且不触发拨号意图，授予后 ACTION_CALL 拉起；通知读取改密封结果，未开使用权回 special_settings 缺权（顺修引导文案错字），旧 200 空回契约同步更新指南与 Skill。
- 2026-12-12 | 清单：补 CALL_PHONE，ACCESS_FINE/COARSE 摘除 maxSdkVersion=30（保留蓝牙扫描 neverForLocation）；APK 门禁补拨号声明与定位不限版本校验，telephony 特性声明沿 t0183 修复口径已在清单。
- 2026-12-12 | 环境：整套单测仍以分片复验（单 worker 累积堆溢出为既有不稳定）；真机黑盒须干净构建加绝对路径安装双验路由响应，避免增量 dex 与错误 APK 路径假象。
- 2026-12-12 | Round 1 代码 FAIL 三条 important 与测试五条 minor 一并修复：相机资源生命周期、定位取消信号、拨号编码与注释口径，及服务关闭/字段、通知内容、门禁负例、状态回读、失败映射五组补强；Round 2 测试新增三条 minor 一并顺修。AC 撤回后重验再打勾。
- 2026-12-12 | Round 1 代码 FAIL 三条 important 与测试五条 minor 一并修复：相机资源原子引用持有加迟到回调自关、定位 CancellationSignal 取消、拨号 fromParts 编码防 # 截断；补服务关闭/精度时间、通知 Ready 内容、CAMERA 与 neverForLocation 门禁负例、新规格状态回读与失败映射断言。AC 撤回后重验再打勾。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-12T06:32:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0184_code_f0001|important|已修|相机资源改原子引用持有并在收尾统一关闭，迟到回调自关迟到设备，真机拍照复验|src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt Camera2Capture|
|t0184_code_f0002|important|已修|定位请求传入 CancellationSignal，超时与失败路径均取消系统请求|src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt fetchCurrentLocationOnce|
|t0184_code_f0003|important|已修|拨号 URI 改 fromParts 编码，# 不再截断号码，宿主用例断言编码后 dataString|src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt dialPhone|
|t0184_code_f0004|minor|已修|监听服务注释改统一缺权契约口径|src/app/src/main/java/com/obot/app/service/obot_notification_listener_service.kt|
|t0184_test_f0001|minor|已修|补定位服务关闭判定与精度/时间戳字段断言|src/app/src/test/java/com/obot/app/agent/standalone_agent_host_device_caps_test.kt|
|t0184_test_f0002|minor|已修|通知 Ready 内容/auth_target/引导文案断言对齐新契约|src/app/src/test/java/com/obot/app/api/api_full_surface_test.kt|
|t0184_test_f0003|minor|已修|APK 门禁补 CAMERA 与 neverForLocation 校验及负例|scripts/verify_apk_flavors.py; tests/unit/test_verify_apk_flavors.py|
|t0184_test_f0004|minor|已修|新五规格授予态回读正反值与权限列断言|src/app/src/test/java/com/obot/app/api/standalone_runtime_permission_test.kt|
|t0184_test_f0005|minor|已修|相机失败与拨号拉起失败的控制器 500 映射断言|src/app/src/test/java/com/obot/app/api/api_full_surface_test.kt|

### Round 2 (2026-12-12T06:55:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0184_test_f0006|minor|已修|经监听服务真实连接生命周期触达 Ready 分支与授予正值，状态视图同断言|src/app/src/test/java/com/obot/app/api/standalone_runtime_permission_test.kt|
|t0184_test_f0007|minor|已修|门禁负例补无标记/限版本/缺 CALL_PHONE 三情形|tests/unit/test_verify_apk_flavors.py|
|t0184_test_f0008|minor|已修|拍照后端失败断言不留新文件（目录前后对比）|src/app/src/test/java/com/obot/app/agent/standalone_agent_host_device_caps_test.kt|

### Round 3 (2026-12-12T06:01:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0184_test_f0009|minor|已修|连接态用例补缓存种子记录并精确断言五字段映射|src/app/src/test/java/com/obot/app/api/standalone_runtime_permission_test.kt|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`test_cmd` 全量通过（`pytest tests/unit` 484 passed、Gradle assemble/packageStandaloneRelease 通过且 APK 门禁含新校验、App 单测分片 8 包全量通过、lint 通过、模板契约 416 passed）
- 黑盒：MEIZU 20 干净构建绝对路径安装后经 adb forward 验证：权限视图 11 项授予态、通知未开回 403（本机已开使用权故回真实通知）、定位未授回 403、拨号无效号码 400 与未授 403、相机未授 403；授相机后真机静默拍照得 342672 字节 JPEG 并经文件直读回读校验魔数，撤销还原后状态回 false；确定性回归 `test_testapp.py` 11/11 通过
- review：full 双路 Round 4 均 PASS（Round 1 九条与 Round 2/3 新增 minor 全部已修并逐轮复核消除）
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 相机落盘凭路径取回、单次定位、直接拨号与通知读取缺权闭环落地，定位权限解开版本限制。

### 长期文档闭环

- 在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）：`docs/specs/lan_bridge_fleet_control.md` 已登记 t0184 并新增相机/定位/拨号/通知条目；指南、用户侧 Skill（含模板镜像）与 `docs/blueprint/testing.md` 已同步新端点与结论。
