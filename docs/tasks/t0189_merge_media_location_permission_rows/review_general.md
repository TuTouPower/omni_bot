# Task review t0189（reviewer_focus: 通用）

- task：`t0189_merge_media_location_permission_rows`
- spec：`docs/tasks/t0189_merge_media_location_permission_rows/task.md`
- diff_anchor：`9e9c0b0e0dc0133ebf1e4840c84ac0e7323b2339`
- target：`git diff 9e9c0b0e0dc0133ebf1e4840c84ac0e7323b2339`
- round：1
- reviewed_at：2026-12-12T18:49:10+08:00

reviewed_scope: e31f7cb17087cc57

## Findings

### t0189_gen_f0001 - AC-0006 红米半边无截图证据，无法支撑打勾

- 严重度：important
- 锚点：AC-0006
- 位置：`docs/tasks/t0189_merge_media_location_permission_rows/evidence/`（仅 `meizu_permission_rows.png`、`meizu_media_audio_dialog.png`、`meizu_media_photos_dialog.png`、`meizu_location_dialog.png` 四图）；`docs/tasks/t0189_merge_media_location_permission_rows/progress.md:35,56` 声称红米截图入仓
- 问题：AC-0006 要求双机真机且「截图留证」，红米部分为「设置页 8 行呈现一致」。复验在全仓搜索无 t0189 红米截图（仅 t0187 旧证据目录有合并前红米图）。魅族三图经 reviewer 目视核对：相册行（含四标准名、已授予 1/8）、照片视频窗（含选择照片和视频/全部允许）、音频窗、定位精确/大致二选一弹窗均成立；红米（Android 13 / SDK33）无任何可核证据，打勾覆盖了未留证的半边验收，progress 自述「截图入仓」与实际不符。
- 建议：补拍红米设置页 8 行截图入仓 `evidence/`（至少含相册行标准名不含部分照片常量与汇总 /8），或撤回 AC-0006 打勾并在 progress 记红米走查未留证原因后重验。

### t0189_gen_f0002 - AC-0006 契约文本漂移无用户确认留痕

- 严重度：minor
- 锚点：AC-0006（契约区 drift 警告）
- 位置：`docs/tasks/t0189_merge_media_location_permission_rows/task.md:35`
- 问题：规格基准版 AC-0006 为「相册一行一次拉起合并系统弹窗（图/视/音同窗可选）」，实施期改写为「系统依次呈现音频窗与照片视频窗」。改写与魅族平台实测一致（图/视同窗、音频独立窗），且保留「一次拉起、照片窗含部分授权」原意，属描述纠正而非降标；但 diff 内无用户确认该 AC 变更的留痕，仅有实施笔记的真机走查记录。
- 建议：补一行用户确认记录（谁、何时确认同窗改为依次双窗），处置归改 spec 留痕，不要求改代码。

### t0189_gen_f0003 - 单项行标题剥括号超出 spec 范围且依赖不可核的用户复核自述

- 严重度：minor
- 锚点：AC-0001（8 行命名含「通知使用权」；范围仅授权相册/定位合并与标准名展示，未授权单项行改名）
- 位置：`src/app/src/main/java/com/obot/app/ui/permission_center_ui.kt:88`（`displayTitle` 正则剥尾部括号注记）；`src/app/src/test/java/com/obot/app/ui/permission_center_ui_test.kt:89` 断言「所有文件访问」「通知内容读取」且不含括号注记
- 问题：界面标题由注册表全名改为剥括号短名（「所有文件访问（公共目录）」→「所有文件访问」、「通知内容读取（通知使用权）」→「通知内容读取」），API 标题与注册表未动故无契约破坏；但该变更不在契约区范围/AC 内，唯一依据是 progress 自述「用户复核后条目标题去括号」，reviewer 无独立证据核实。点击拉起行为未变（`launchGroupAuth` else 分支仍走 `launchAuth`），故不升级严重度。
- 建议：将去括号口径补记入契约区范围或留用户确认记录；否则回退全名展示。

### t0189_gen_f0004 - 汇总计数将相册部分授予计为已授予，口径未在 spec 锁定且无测试

- 严重度：minor
- 锚点：AC-0005（「按可见行计（已授予 x/8）…与逐行状态一致」）
- 位置：`src/app/src/main/java/com/obot/app/ui/permission_center_ui.kt:60` 与 `:84`（`state != GroupState.DENIED` 即计入）；`src/app/src/test/java/com/obot/app/ui/permission_center_ui_test.kt:165` 只断言全授予组合的 3/8
- 问题：定位粗略（行文案「已授予（粗略）」）计入已授予与 spec「任一 granted 即满足能力」一致；但相册部分授予行文案为「部分授予」且仍给「去授权」，汇总却计入已授予 x/8，与逐行文案不完全同口径。spec 风险区已点名「计数与单项事实脱节会误导状态（尤其相册部分授予）」，现行口径（`permission_center_ui.kt:53` 注释自述任一授予即计入）不在契约区明文锁定，且无任何用例断言部分态下的汇总值，口径靠注释单方定义。
- 建议：在 spec 范围补明「部分授予计/不计入 x/8」二选一口径，并补一条按组计数断言（含相册部分授予、定位粗略两态）锁定。

## 结论

- 本轮新发现：4 条（important 1、minor 3）
- 未进表的提示：魅族 `meizu_permission_rows.png` 截图下沿截于「直接拨号」行，末行通知行未入镜（8 行数与末行由单测覆盖，不另出 finding）；其余视角（安全/契约·Breaking/性能·资源/架构·可维护性/健壮性·可观测）已扫 diff：注册表与 API 文件零改动、拉起权限集为固定注册表常量无外部输入、无新日志面，分组层单次探针复用无可观测缺陷
- 总体判断：实现与单测层 AC-0001~0005 经独立重跑复验成立，但 AC-0006 红米半边无留证证据、打勾不成立，存在未解决 important，FAIL
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。重跑 6 类定向测试 27 项全绿（8 行构建断言 `permission_center_ui_test.kt:73`、双界面接线、注册表框架测试），且 diff 文件清单证实 `PermissionRegistry`/API 零改动，单项行拉起仍走 `launchAuth`
- AC-0002：TICK-VALID，re_verified。SDK34 相册三态与合并拉起精确权限集断言重跑通过（`permission_center_ui_test.kt:353,376`），代码 `permission_center_ui.kt:145` 三态分派与 `:266` 只补未授予项并集（含部分照片配对）与 AC 一致
- AC-0003：TICK-VALID，re_verified。定位三态与「只请求精细权限」精确集合断言重跑通过（`permission_center_ui_test.kt:115,129`），授予态无申请动作由 `permission_center_ui.kt:160` 分派保证
- AC-0004：TICK-VALID，re_verified。每行标准名由 `permission_center_ui.kt:223` 对全部组统一输出且多行断言覆盖；特殊条目仍走 t0188 单源探针，`PermissionGrantProbeTest` 与双端一致性用例重跑全绿，魅族截图亦见标准名全名展示
- AC-0005：TICK-VALID，re_verified。`grantedCount` 总数断言 8（`permission_center_ui_test.kt:168`）与两界面 onResume 刷新接线测试重跑通过，汇总与逐行同一次探针结果（`permission_center_ui.kt:60,84`）
- AC-0006：TICK-VOID，trust_prior。魅族四图已由 reviewer 目视核对成立，但红米半边在仓库内无截图证据（evidence 仅四张魅族图），无法独立复验，依赖实施侧自述不足以支撑打勾

coverage = 5 / 6

verdict: FAIL

## Round 2 (2026-12-12T18:51:40+08:00)

reviewed_scope: 00553a60fce6727f

- 前轮 finding 复核：`t0189_gen_f0001` 已消除——新增 `evidence/redmi_permission_rows.png` 经 reviewer 目检为红米设置页全图，相册/所有文件/通讯录/短信/相机/定位/直接拨号/通知内容读取 8 行齐全，相册标准名仅图/视/音三项不含部分照片常量；`t0189_gen_f0002` 已消除——AC-0006 依次双窗口径与魅族实测截图一致，处置表留痕用户「继续」确认；`t0189_gen_f0003` 已消除——契约范围新增「界面条目标题不带括号注记」明文（`task.md` 范围区），与实现 `displayTitle` 一致；`t0189_gen_f0004` 已消除——AC-0005 明文部分组计数口径，新增 `sdk34_grantedCount_countsPartialGroups` 断言相册部分与定位粗略各计入 1/8，reviewer 删测试缓存后实际重跑 17 项全绿。
- 本轮新发现：0 条；修复仅涉测试/文档/证据，生产代码 `permission_center_ui.kt` 与 Round 1 同版（diff 统计未变），无新引入问题。
- 未进表的提示：无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`PermissionCenterUiTest` 13 项重跑全绿且 diff 清单证实注册表/API 零改动，两端同源接线不变。
- AC-0002：TICK-VALID，re_verified。SDK34 相册三态与合并拉起精确权限集用例重跑通过，部分授予只补未授予项行为未变。
- AC-0003：TICK-VALID，re_verified。定位三态与只请求精细权限精确集合断言重跑通过，授予态无申请动作不变。
- AC-0004：TICK-VALID，re_verified。红米与魅族截图均见各行标准权限常量名全名，特殊条目仍走 t0188 单源探针且断言覆盖。
- AC-0005：TICK-VALID，re_verified。AC 明文部分组计数口径后新增按组计数用例（相册部分、定位粗略各 1/8）实际重跑通过。
- AC-0006：TICK-VALID，re_verified。魅族三窗截图与新补红米设置页 8 行截图均经 reviewer 目检成立，双机留证齐全。

coverage = 6 / 6

verdict: PASS
