---
tid: "t0180"
slug: "full_permissions_storage_contacts_sms"
title: "全部可选权限能力预埋与按需授权闭环"
kind: "entry"
created_at: "2026-12-12T02:41:53+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0180_full_permissions_storage_contacts_sms"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "86982e73fad2707fc1ce488d278dbeb30b62dc93"
spec_source_sha: "ff5d30e269b1d79c59452d060c96a467d8df2132"
depends_on: "t0179"
conflicts_with: "t0181"
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-12T03:07:01+08:00 | promoted: draft -> todo (review_level=full)
- 2026-12-12 | 统一按需授权框架（方案 A）：新增权限注册表与状态视图、403 统一缺权结构（PERMISSION_REQUIRED）、`POST /v1/permissions/request` 拉起接口与透明 `PermissionRequestActivity` 承载页（运行时弹窗；永久拒绝转应用详情）；框架注册点供 t0183/t0184 按批追加条目。
- 2026-12-12 | 媒体打通：清单补 READ_MEDIA_IMAGES/VIDEO/AUDIO、READ_MEDIA_VISUAL_USER_SELECTED 与 READ_EXTERNAL_STORAGE（maxSdk 32）；宿主列表/下载改为密封结果（Missing/Ready、Found/Missing/NotFound），无任何媒体权限回缺权不再静默降级或伪装 404，授权范围以 all_visible/partial_visible 据实标示；补齐音频媒体查询与按 mime 权限分段判定（图片含部分照片授权）。
- 2026-12-12 | 极简解封：`MinimalUnsupportedRoutes` 移除语音段，极简模式下 voice/listen 与 voice/transcript 照常执行，tasks/vlm-profiles/wake-words 保持 501；APK 结构门禁脚本补媒体权限组校验。
- 2026-12-12 | 验证环境：整套单测单 worker 累积堆溢出为既有不稳定（t0179 已记录同型卡死），本轮以分片 8 包独立 worker 全量复验通过；真机黑盒经面板一键自愈重绑恢复监听后验证权限状态与缺权响应。
- 2026-12-12 | Round 1 双路 review FAIL 后修复：下载按集合完全可见性分类（不可见集合回 Missing、全可见空游标才回 NotFound），列表逐集合容错且 scope 据实降级；media_partial 仅 SDK≥34 注册并配对图片权限拉起；接口媒体/权限四方法去默认实现；新增宿主级假 MediaStore 矩阵测试、生产运行时拉起分发测试、授权页授予回调与 APK 门禁负例。`deleteMedia` 顺带补音频集合。
- 2026-12-12 | Round 2 双路 PASS 后顺修四条 minor：scope 按降级集合数标定（部分降级 partial_visible）、不可见下载标识契约文档化为第一项缺失权限优先级并补零权限下载音频用例锁定、部分照片夹具补未选行与下载字节断言、授权页补请求发起断言与拒绝分支纯逻辑测试；AC 撤回后重验再打勾。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-12T05:48:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0180_code_f0001|important|已修|下载分类改按集合完全可见性判定：无行且存在不可见集合回对应 Missing，全集合可见空游标才回 NotFound；宿主级假 MediaStore 矩阵测试覆盖|src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt downloadMedia|
|t0180_code_f0002|important|已修|列表改逐集合独立容错：单集合异常仅该集合回退自有项，all_visible 降级时 scope 据实标注，回退失败向上抛出不再吞错空列表|src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt listMedia|
|t0180_code_f0003|minor|已修|media_partial 仅 SDK≥34 注册，拉起改图片权限配对请求|src/app/src/main/java/com/obot/app/api/permission_framework.kt|
|t0180_code_f0004|minor|已修|接口四方法去除默认实现，全部 runtime 与测试替身显式覆写|src/app/src/main/java/com/obot/app/api/open_api_runtime.kt|
|t0180_test_f0001|important|已修|新增宿主级假 MediaStore 提供者矩阵测试（sdk33 全矩阵 + sdk34 部分照片）|src/app/src/test/java/com/obot/app/agent/standalone_agent_host_media_test.kt|
|t0180_test_f0002|important|已修|新增生产运行时拉起分发三态测试与授权页授予回调用例|src/app/src/test/java/com/obot/app/api/standalone_runtime_permission_test.kt|
|t0180_test_f0003|minor|已修|APK 门禁脚本媒体断言补缺权限与存储上限负例|tests/unit/test_verify_apk_flavors.py|

### Round 2 (2026-12-12T05:57:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0180_code_f0005|minor|已修|不可见下载标识契约明确为第一项缺失媒体权限（图片→视频→音频优先级），已写入接口文档并以零权限下载音频用例锁定|docs/guides/open_api.md; src/app/src/test/java/com/obot/app/agent/standalone_agent_host_media_test.kt|
|t0180_code_f0006|minor|已修|scope 按降级集合数标定：部分降级 partial_visible、全降级才 app_written_only，补全授予单集合异常用例|src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt listMedia|
|t0180_test_f0004|minor|已修|部分照片夹具补未选他人图片行并断言不可见，下载成功补字节内容断言|src/app/src/test/java/com/obot/app/agent/standalone_agent_host_media_test.kt|
|t0180_test_f0005|minor|已修|授权页补请求发起断言与拒绝转设置纯逻辑双分支断言|src/app/src/test/java/com/obot/app/ui/permission_request_activity_test.kt|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`test_cmd` 全量通过（`pytest tests/unit` 483 passed、Gradle assemble/packageStandaloneRelease 通过且 APK 结构门禁含媒体组校验、App 单测分片 8 包全量通过、模板契约 416 passed）
- 黑盒：MEIZU 20 安装新 Debug APK 并经面板一键自愈重绑恢复监听；`GET /v1/permissions` 回四项媒体权限未授予状态，`GET /v1/media` 回 403 `PERMISSION_REQUIRED` 结构化缺权响应（非空列表/404）；确定性设备回归 `test_testapp.py` 11/11 通过；拉起接口的真机弹窗未触发（由授权页 Robolectric 用例覆盖）
- review：full 双路 Round 3 均 PASS（Round 1 七条与 Round 2 四条 minor 均已修并逐条复核消除）
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 统一按需授权框架（状态视图、缺权结构、拉起接口与承载页）落地，媒体组权限完成声明并打通图/视/音的授权矩阵，极简模式解除录音/转录拦截。

### 长期文档闭环

- 在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）：`docs/specs/standalone_voice_assistant.md` 已登记 t0180 并新增可选权限框架条目；`docs/guides/open_api.md` 与用户侧 Skill（含模板镜像）已补权限端点与媒体新语义；`docs/blueprint/testing.md` 已补 t0180 结论。
