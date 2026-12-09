# bundle_local_docs_tasks_early

## responsibilities

- 历史 task 工作区前段 t0001-t0079 共 77 个任务目录 326 文件：task.md 77、progress.md 77、handoff.json 60、review_code.md 53、review_test.md 53、review_general.md 6
- 60 个任务 done（59 standard + t0062 direct），17 个 t0063-t0079 为 dropped/combined 的迁移重复项（与 t0006-t0022 同 slug，note 注明 transferred 转办闭环）
- 内容覆盖早期取屏/会话、HID 命令与固件、BLE HID 与语音、端侧独立运行时、统一 HID 契约、Mac 回归边界与 harness 系列任务的规格与回执存档

## interfaces

- 状态权威在 progress.md front matter（tid/slug/status/delivery_mode/depends_on），与 handoff.json 的 tid/status 逐一核对一致
- handoff.json 含 base_sha/spec_source_sha/branch/review_scope/follow_up_tasks（无独立 head_commit 字段，以 base_sha+branch 为交付锚），60 个分支名与目录一一对应
- 16 个任务声明 depends_on 链（如 t0047→t0046→t0045、t0052-t0053、t0057-t0060），见 t0038/t0040-t0044/t0046-t0049 等 progress front matter

## dependencies

- 现行规格 docs/specs/standalone_voice_assistant.md 的 tasks 清单登记 t0033-t0061 等早期任务并列 t0127 等后续任务，属注册表而非现行行为声明
- handoff follow_up 指向后续单元任务：t0005→t0062、t0009→t0088/t0089、t0029→t0090、t0032-t0038→t0092-t0098、t0051→t0101、t0055→t0103、t0056→t0102
- 外部参照：ESP32 core 4.0.0 契约链接（t0063 task.md:11）、.scratch 临时证据（34 文件引用，见 f_docstasks_e_03）

## flows

- task.md 契约区 ACCEPTANCE（AC-NNNN 打勾）→ review_code/review_test 多轮（FAIL 后修复追加新轮，终轮 verdict）→ finish 生成 handoff.json 并置 progress status=done
- pNNN 遗留迁移流：原始 bug 报告落 t0063-t0062 等任务（t0062 为 p001 resolved、t0063-t0079 为 p002 起 combined 转办），再由 t0006-t0022 正式任务修复承接

## constraints

- 历史回执以当时代码状态为准：路径与包名（com.aifei）已随更名/删脚本演进，正文不应回写改史，宜加迁移/取代注记（f_docstasks_e_02、f_docstasks_e_06）
- progress front matter 只经 task.py 修改；reviewer 仅写 review\_\*.md，订正页头路径须同步渲染模板而非只改生成物（f_docstasks_e_01）
- dropped 任务以 progress note+resolution=combined 为闭环依据，正文模板占位不构成状态权威（f_docstasks_e_05）

## decisions

- t0063-t0079 以 dropped-resume combined 转办至 t0006-t0022，progress note 与实施笔记双处留痕，核对 17 对同 slug 配对一致
- Mac 侧 Python 决策运行时（t0001）与 Mac 整屏接收（t0007）已被端侧独立架构取代，现行以 blueprint architecture.md:3 与 README.md:90 为准
- 固件 默认纯鼠标（t0043）演进为统一多点触控+相对鼠标固件（architecture.md:45），无键盘口径保留、纯鼠标措辞与编译开关口径已变

## evidence

- 脚本逐文件读取 326 文件并分类（task/progress/handoff/review 文本），无证据附件类文件（设备 dumpsys 原文不在本单元，dumpsys 33 处均为窗口查询讨论）
- 状态核对：progress 60 done/17 dropped，tid/slug 与目录零不匹配；59 个 standard done 任务 AC 编号无重复无乱序且全部勾选，0 个未勾选；t0062 例外见 f_docstasks_e_07
- review 终判核对：112 个 review 文件以最后一处 verdict 计无 FAIL 残留（多轮 FAIL→修复→PASS 追加模式），handoff review_scope 与 review 文件一致零不匹配
- handoff 锚点核对：60 个 handoff 的 base_sha/spec_source_sha/legacy_impl_sha 全部为当前 HEAD 252750f1 的祖先，branch 均为已合并删除的历史分支名（本地仅 main），无悬空 sha
- 安全扫描（不复制秘密）：邮箱 0、token 长值赋值 0、sk- 0、私钥头 0、真实 MAC 0（占位 2 处）；绝对路径 8 处见 f_docstasks_e_04；相对 Markdown 链接 134 个中死链 2 个见 f_docstasks_e_01
- 现行引用抽查：blueprint/README 未发现引用已删 Mac 脚本或 aifei 包名的现行有效错误（docs/findings/d0004 的 com.aifei.testapp 为 2026-12-03 实测历史记录，属 findings 单元）；spec tasks 注册表含早期任务属登记性质

## uncertainties

- 深度限制如实披露：326 文件以脚本逐文件读取并核对类型/front matter 状态/AC/引用/链接/敏感模式，约 2.4 万行正文未逐字人工通读；done 与后续任务的语义矛盾以契约抽样（t0001/t0007/t0043 等）+ 现行 blueprint/README 对照判定，非全量语义审计
- 历史路径存在性以当前 HEAD 工作树核对，未逐路径用 git log --follow 考证每个路径在任务时点的存续区间；已删除脚本的删除时点未逐条定位
- 密钥扫描为正则模式覆盖（邮箱、token/key 赋值、Bearer、sk-、私钥头、MAC、绝对路径、私有网段），Bearer 6 处经掩码复核为中文误报；不能排除编码/拆分形态秘密，亦未做 git 历史全量扫描
- 未执行任何构建或测试：历史 review 的 PASS 与 handoff 测试结论仅作静态文本核对（含终轮 verdict 与 review_scope 一致性），不代表当前可复现通过
- 与后续任务（t0080+）的矛盾仅经本单元 handoff follow_up/depends_on 与现行 blueprint 抽样确认，未审阅 late 单元全文，取代关系的完整链条以各后续任务 task.md 为准待交叉复核

## Findings

- [Medium][90] docs/tasks/t0001_agent_runtime/review_general.md:4 — review 页头任务路径使用三位数目录名（t001\_），108 个 review 文件自引用死链

    - ID: f_docstasks_e_01; verification: static
    - Evidence: docs/tasks/t0001_agent_runtime/review_general.md:4 与 :28 写 docs/tasks/t001_agent_runtime/task.md、progress.md，实际目录为 t0001_agent_runtime; 脚本逐文件扫描：112 个 review 文件中 108 个含 docs/tasks/t\<三位数>\_ 路径共 175 处，页头反引号路径全部不存在（如 t0003 review_general、t0005 review_code/test 同形）; 附带同类死链：全单元 134 个相对 Markdown 链接中 2 个失效，docs/tasks/t0030_current_docs_consistency/review_code.md:30 与 review_test.md:81 的 src/testapp 按相对路径解析不存在（实际在仓根 src/testapp）
    - Impact: review 回执页头权威定位路径不可打开，批量生成错误掩盖在已 PASS 的历史回执中，后续按路径追溯证据会落空；t0030 链接误导测试靶场位置
    - Fix: 批量订正 review 页头为实际 tNNNN\_ 目录名、t0030 链接改根相对或相对正确层级，并在 review 渲染源头修正 tid 格式化（生成物之外改模板）

- [Medium][85] docs/tasks/t0007_screen_share_launch_consent/task.md:25 — 多项 done 契约已被现行端侧架构取代但未标记 superseded（Mac 决策运行时、Mac 整屏共享、纯鼠标默认）

    - ID: f_docstasks_e_02; verification: static
    - Evidence: docs/tasks/t0001_agent_runtime/task.md:11 与 :28 以 scripts/ 下 Python 运行时与 tests/e2e/e2e_agent.py 为 Mac 侧决策编排；现行 docs/blueprint/architecture.md:3 定 Mac 不参与运行期画面接收或决策编排，README.md:90 明示不再启动 Mac 侧接收端或 Python 决策编排，scripts/agent_runtime.py 与 tests/e2e/e2e_agent.py 当前均不存在; docs/tasks/t0007_screen_share_launch_consent/task.md:25-26 已勾选 AC 约束外部启动开始整屏共享、支持配件入口共享流程；现行 architecture.md:3 规定 Mac 不参与运行期画面接收，scripts/screen_receiver.py 已不存在; docs/tasks/t0043_esp32_mouse_only_default_hid/task.md:11-13 与 :28 定默认纯鼠标且保留可选编译开关；现行 architecture.md:45 为 USB/BLE MT 直驱触控+相对鼠标统一固件且明示移除全部旧单模与实体键盘编译开关; 三任务 progress front matter 均为 done/standard，task.md 内无 superseded/被取代标记或替代链接
    - Impact: 按 task.md 契约区当作现行规格阅读会得到已删除的 Mac 运行时/共享接收端与纯鼠标口径，与 blueprint 现行真相冲突
    - Fix: 在 t0001/t0007/t0043 task.md 顶部加 superseded 横幅，注明取代时点与替代依据（blueprint architecture.md 及后续 task），保留原文作历史追溯不改写 AC

- [Medium][85] docs/tasks/t0001_agent_runtime/review_general.md:28 — 多项 AC 证据锚定 .scratch 临时文件，仓内不可复现

    - ID: f_docstasks_e_03; verification: static
    - Evidence: 脚本扫描 326 文件：34 个文件引用 .scratch/ 路径（如 t0001 review_general、t0007 review_test.md:28、t0009 review_code.md:180、t0029 handoff.json:6）; t0001 review_general.md:28 AC-0005 以 trust_prior 依赖 .scratch/chinese_input_e2e.json 与 .scratch/regression_summary.json，而该目录为 gitignore 的一次性草稿区、repo-cleanup 默认清理对象，文件不在本单元 326 文件内（单元仅 task/progress/handoff/review 文本）; 同类 trust_prior/待补验残留见 t0033 progress.md:69、t0038 progress.md:72 转 p033/p037 待补验的记录
    - Impact: 历史黑盒/真机结论的关键证据不在仓内，无法复核 AC 打勾真实性，与 TDD/证据留存要求相悖
    - Fix: 将关键证据的结论摘要与结构化结果回填对应 progress.md/handoff.json（不复制大体积日志），.scratch 仅作过程引用并标注已失效

- [Low][95] docs/tasks/t0011_receiver_tls_accept/review_code.md:119 — 绝对本地路径残留 8 处/5 文件，泄露本机目录布局（仅报位置与类型，未复制路径原文）

    - ID: f_docstasks_e_04; verification: static
    - Evidence: 脚本扫描 /Users/ 绝对路径共 8 处：docs/tasks/t0011_receiver_tls_accept/review_code.md:119、docs/tasks/t0029_template_cleanup_pyd/task.md:60、docs/tasks/t0036_app_ble_hid_input_bridge/review_code.md:102,143,183,217、docs/tasks/t0061_firmware_tap_hold_duration_stabilization/progress.md:39,41; 类型为本机用户名+工具链/仓外模板目录绝对路径（pytest/python shim/Arduino 库目录等），非仓内相对路径; 同扫描负结论：真实邮箱 0、token=赋值长值 0、sk- 0、私钥头 0；t0056 两处 MAC 为 aa:bb:cc:dd:ee:01 占位地址；6 处 Bearer 正则命中经掩码复核为中文普通词误报，无秘密原文
    - Impact: 仓内含 LICENSE，绝对路径随仓分发暴露个人用户名与本地工具链布局，属低风险隐私残留
    - Fix: 将绝对路径改为仓内相对路径或脱敏占位（如 <local-python>/pytest），逐处订正

- [Low][90] docs/tasks/t0034_esp32_mic_wake_ble_audio/progress.md:65 — 模板占位残留：17 个 dropped 收尾报告未填、t0034 done 结果行未填、4 个 done 残留 Round N 模板表

    - ID: f_docstasks_e_05; verification: static
    - Evidence: 17 个 dropped 任务（t0063-t0079）progress.md 收尾报告均含待执行时填写与结果：全部满足 / 未满足 如 docs/tasks/t0063_hid_session_release/progress.md:45-53，关闭原因为 front matter note 的 transferred to t0006-t0022 combined; docs/tasks/t0034_esp32_mic_wake_ble_audio/progress.md:65 已 done 的结果行仍为模板占位全部满足 / 未满足（同段测试/黑盒/review 已填写）; Round N (YYYY-MM-DD...) 模板表连同 t000_code_f001 示例行残留于 4 个 done 任务：t0007、t0034（:52-58）、t0039、t0043 的 progress.md
    - Impact: 已关闭任务的收尾报告自相矛盾（占位未决 vs front matter done/dropped），单读正文无法判定最终结果
    - Fix: dropped 收尾改为 transferred 目标与闭环说明；t0034 结果行按实际填写；删除 4 个 done 中未使用的 Round N 模板段

- [Low][90] docs/tasks/t0005_app_capture_resilience/progress.md:33 — 代码路径引用 211 个现已不存在（1879 处，主因 com.aifei→com.aiou 包更名与 Mac 脚本删除），无迁移备注

    - ID: f_docstasks_e_06; verification: static
    - Evidence: 脚本对反引号 src/tests/scripts/docs/.repo_template 路径逐一存在性核对：存在 1962 处、不存在 1879 处共 211 个不同路径，其中 com/aifei 包路径 101 个不同路径（如 t0005 progress.md:33-34 的 com.aifei.agent frame_throttle/reconnect_backoff，现状包名为 com.aiou、com/aifei 目录不存在）; 高频失效路径：tests/e2e/e2e_agent.py 242 处、tests/unit/test_e2e_agent.py 202 处、scripts/agent_runtime.py 157 处、scripts/screen_receiver.py 30 处，均为已删除的 Mac 侧脚本; 注：done 任务正文中的路径在历史时点真实存在，此项问题在引用不可达且无 aifei→aiou/脚本迁移说明，而非历史造假
    - Impact: 按路径追溯历史证据大面积落空，读者无法区分已更名、已删除与笔误三类失效
    - Fix: 在受影响任务或单元索引加一页路径迁移注记（com.aifei.agent→com.aiou.agent、已删 Mac 脚本清单与替代入口），不改写历史证据原文

- [Low][85] docs/tasks/t0062_app_unit_test_boundaries/task.md:1 — t0062 done(direct) 的 task.md 无契约区与 AC，豁免依据仅见 progress.md

    - ID: f_docstasks_e_07; verification: static
    - Evidence: docs/tasks/t0062_app_unit_test_boundaries/task.md 全文 9 行仅背景（来源 t005 遗留、p001 迁移），无契约区/验收标准，脚本核对 60 个 done 中仅此 1 个无 AC 编号; 豁免说明在 progress.md:47-49（历史直修迁移、AC 判定草稿直修不适用、delivery_mode=direct），其余 59 个 done 任务均有 AC 且全部勾选、无未勾选 AC
    - Impact: 单读 task.md 无法得知该 done 的验收口径与验证方式，与契约区非空约定不一致
    - Fix: 在 task.md 顶部补迁移横幅，写明 direct 豁免依据、替代验证（定向单测）与 p001 闭环结论，与 progress.md:46-49 一致

## views

```json
{
  "security": {
    "status": "completed",
    "reviewer": "subagent_local_docs_early"
  },
  "correctness": {
    "status": "not_applicable",
    "reviewer": "subagent_local_docs_early",
    "reason": "本单元为历史 task 存档（task/progress/handoff/review 文本），非可执行代码；已核对现行 blueprint/README 对早期结论的引用，冲突项记为 documentation finding f_docstasks_e_02"
  },
  "contracts": {
    "status": "not_applicable",
    "reviewer": "subagent_local_docs_early",
    "reason": "存档契约区为历史时点规格而非现行接口契约；与现行架构冲突的过时契约记为 f_docstasks_e_02，未发现现行有效契约引用错误"
  },
  "performance": {
    "status": "not_applicable",
    "reviewer": "subagent_local_docs_early",
    "reason": "存档文本无可执行逻辑、查询或 IO 路径，性能视角不适用"
  },
  "design": {
    "status": "not_applicable",
    "reviewer": "subagent_local_docs_early",
    "reason": "存档文本非代码架构；结构问题以文档视角的重复、死链与过时标记缺失覆盖"
  },
  "robustness": {
    "status": "not_applicable",
    "reviewer": "subagent_local_docs_early",
    "reason": "存档文本无错误处理/容错运行时路径，健壮性视角不适用"
  },
  "tests": {
    "status": "not_applicable",
    "reviewer": "subagent_local_docs_early",
    "reason": "本单元仅记录历史测试结论与回执文本，未重跑任何测试；证据可复现性问题记为 documentation finding f_docstasks_e_03"
  },
  "documentation": {
    "status": "completed",
    "reviewer": "subagent_local_docs_early"
  }
}
```

## files_reviewed

```json
[
  "docs/tasks/t0001_agent_runtime/handoff.json",
  "docs/tasks/t0001_agent_runtime/progress.md",
  "docs/tasks/t0001_agent_runtime/review_general.md",
  "docs/tasks/t0001_agent_runtime/task.md",
  "docs/tasks/t0003_firmware_offline_compile/handoff.json",
  "docs/tasks/t0003_firmware_offline_compile/progress.md",
  "docs/tasks/t0003_firmware_offline_compile/review_general.md",
  "docs/tasks/t0003_firmware_offline_compile/task.md",
  "docs/tasks/t0005_app_capture_resilience/handoff.json",
  "docs/tasks/t0005_app_capture_resilience/progress.md",
  "docs/tasks/t0005_app_capture_resilience/review_code.md",
  "docs/tasks/t0005_app_capture_resilience/review_test.md",
  "docs/tasks/t0005_app_capture_resilience/task.md",
  "docs/tasks/t0006_hid_session_release/handoff.json",
  "docs/tasks/t0006_hid_session_release/progress.md",
  "docs/tasks/t0006_hid_session_release/review_code.md",
  "docs/tasks/t0006_hid_session_release/review_test.md",
  "docs/tasks/t0006_hid_session_release/task.md",
  "docs/tasks/t0007_screen_share_launch_consent/handoff.json",
  "docs/tasks/t0007_screen_share_launch_consent/progress.md",
  "docs/tasks/t0007_screen_share_launch_consent/review_code.md",
  "docs/tasks/t0007_screen_share_launch_consent/review_test.md",
  "docs/tasks/t0007_screen_share_launch_consent/task.md",
  "docs/tasks/t0008_agent_action_scope/handoff.json",
  "docs/tasks/t0008_agent_action_scope/progress.md",
  "docs/tasks/t0008_agent_action_scope/review_code.md",
  "docs/tasks/t0008_agent_action_scope/review_test.md",
  "docs/tasks/t0008_agent_action_scope/task.md",
  "docs/tasks/t0009_agent_observation_freshness/handoff.json",
  "docs/tasks/t0009_agent_observation_freshness/progress.md",
  "docs/tasks/t0009_agent_observation_freshness/review_code.md",
  "docs/tasks/t0009_agent_observation_freshness/review_test.md",
  "docs/tasks/t0009_agent_observation_freshness/task.md",
  "docs/tasks/t0010_active_window_observation/handoff.json",
  "docs/tasks/t0010_active_window_observation/progress.md",
  "docs/tasks/t0010_active_window_observation/review_code.md",
  "docs/tasks/t0010_active_window_observation/review_test.md",
  "docs/tasks/t0010_active_window_observation/task.md",
  "docs/tasks/t0011_receiver_tls_accept/handoff.json",
  "docs/tasks/t0011_receiver_tls_accept/progress.md",
  "docs/tasks/t0011_receiver_tls_accept/review_code.md",
  "docs/tasks/t0011_receiver_tls_accept/review_test.md",
  "docs/tasks/t0011_receiver_tls_accept/task.md",
  "docs/tasks/t0012_hid_command_integrity/handoff.json",
  "docs/tasks/t0012_hid_command_integrity/progress.md",
  "docs/tasks/t0012_hid_command_integrity/review_code.md",
  "docs/tasks/t0012_hid_command_integrity/review_test.md",
  "docs/tasks/t0012_hid_command_integrity/task.md",
  "docs/tasks/t0013_relative_hid_move_budget/handoff.json",
  "docs/tasks/t0013_relative_hid_move_budget/progress.md",
  "docs/tasks/t0013_relative_hid_move_budget/review_code.md",
  "docs/tasks/t0013_relative_hid_move_budget/review_test.md",
  "docs/tasks/t0013_relative_hid_move_budget/task.md",
  "docs/tasks/t0014_hid_swipe_duration/handoff.json",
  "docs/tasks/t0014_hid_swipe_duration/progress.md",
  "docs/tasks/t0014_hid_swipe_duration/review_code.md",
  "docs/tasks/t0014_hid_swipe_duration/review_test.md",
  "docs/tasks/t0014_hid_swipe_duration/task.md",
  "docs/tasks/t0015_absolute_hid_horizontal_scroll/handoff.json",
  "docs/tasks/t0015_absolute_hid_horizontal_scroll/progress.md",
  "docs/tasks/t0015_absolute_hid_horizontal_scroll/review_code.md",
  "docs/tasks/t0015_absolute_hid_horizontal_scroll/review_test.md",
  "docs/tasks/t0015_absolute_hid_horizontal_scroll/task.md",
  "docs/tasks/t0016_relative_hid_agent_support/handoff.json",
  "docs/tasks/t0016_relative_hid_agent_support/progress.md",
  "docs/tasks/t0016_relative_hid_agent_support/review_code.md",
  "docs/tasks/t0016_relative_hid_agent_support/review_test.md",
  "docs/tasks/t0016_relative_hid_agent_support/task.md",
  "docs/tasks/t0017_hid_cli_raw_dispatch/handoff.json",
  "docs/tasks/t0017_hid_cli_raw_dispatch/progress.md",
  "docs/tasks/t0017_hid_cli_raw_dispatch/review_general.md",
  "docs/tasks/t0017_hid_cli_raw_dispatch/task.md",
  "docs/tasks/t0018_capture_bitmap_cancellation/handoff.json",
  "docs/tasks/t0018_capture_bitmap_cancellation/progress.md",
  "docs/tasks/t0018_capture_bitmap_cancellation/review_code.md",
  "docs/tasks/t0018_capture_bitmap_cancellation/review_test.md",
  "docs/tasks/t0018_capture_bitmap_cancellation/task.md",
  "docs/tasks/t0019_testapp_broadcast_access/handoff.json",
  "docs/tasks/t0019_testapp_broadcast_access/progress.md",
  "docs/tasks/t0019_testapp_broadcast_access/review_code.md",
  "docs/tasks/t0019_testapp_broadcast_access/review_test.md",
  "docs/tasks/t0019_testapp_broadcast_access/task.md",
  "docs/tasks/t0020_advanced_list_filtered_state/handoff.json",
  "docs/tasks/t0020_advanced_list_filtered_state/progress.md",
  "docs/tasks/t0020_advanced_list_filtered_state/review_code.md",
  "docs/tasks/t0020_advanced_list_filtered_state/review_test.md",
  "docs/tasks/t0020_advanced_list_filtered_state/task.md",
  "docs/tasks/t0021_canvas_gesture_finalization/handoff.json",
  "docs/tasks/t0021_canvas_gesture_finalization/progress.md",
  "docs/tasks/t0021_canvas_gesture_finalization/review_code.md",
  "docs/tasks/t0021_canvas_gesture_finalization/review_test.md",
  "docs/tasks/t0021_canvas_gesture_finalization/task.md",
  "docs/tasks/t0022_model_regression_oracle/handoff.json",
  "docs/tasks/t0022_model_regression_oracle/progress.md",
  "docs/tasks/t0022_model_regression_oracle/review_code.md",
  "docs/tasks/t0022_model_regression_oracle/review_test.md",
  "docs/tasks/t0022_model_regression_oracle/task.md",
  "docs/tasks/t0023_device_regression_assertions/handoff.json",
  "docs/tasks/t0023_device_regression_assertions/progress.md",
  "docs/tasks/t0023_device_regression_assertions/review_code.md",
  "docs/tasks/t0023_device_regression_assertions/review_test.md",
  "docs/tasks/t0023_device_regression_assertions/task.md",
  "docs/tasks/t0024_device_regression_empty_filter/handoff.json",
  "docs/tasks/t0024_device_regression_empty_filter/progress.md",
  "docs/tasks/t0024_device_regression_empty_filter/review_code.md",
  "docs/tasks/t0024_device_regression_empty_filter/review_test.md",
  "docs/tasks/t0024_device_regression_empty_filter/task.md",
  "docs/tasks/t0025_android_unit_test_gate/handoff.json",
  "docs/tasks/t0025_android_unit_test_gate/progress.md",
  "docs/tasks/t0025_android_unit_test_gate/review_code.md",
  "docs/tasks/t0025_android_unit_test_gate/review_test.md",
  "docs/tasks/t0025_android_unit_test_gate/task.md",
  "docs/tasks/t0026_agent_regression_error_summary/handoff.json",
  "docs/tasks/t0026_agent_regression_error_summary/progress.md",
  "docs/tasks/t0026_agent_regression_error_summary/review_general.md",
  "docs/tasks/t0026_agent_regression_error_summary/task.md",
  "docs/tasks/t0027_agent_startup_resource_cleanup/handoff.json",
  "docs/tasks/t0027_agent_startup_resource_cleanup/progress.md",
  "docs/tasks/t0027_agent_startup_resource_cleanup/review_code.md",
  "docs/tasks/t0027_agent_startup_resource_cleanup/review_test.md",
  "docs/tasks/t0027_agent_startup_resource_cleanup/task.md",
  "docs/tasks/t0028_agent_cli_max_steps_exit/handoff.json",
  "docs/tasks/t0028_agent_cli_max_steps_exit/progress.md",
  "docs/tasks/t0028_agent_cli_max_steps_exit/review_code.md",
  "docs/tasks/t0028_agent_cli_max_steps_exit/review_test.md",
  "docs/tasks/t0028_agent_cli_max_steps_exit/task.md",
  "docs/tasks/t0029_template_cleanup_pyd/handoff.json",
  "docs/tasks/t0029_template_cleanup_pyd/progress.md",
  "docs/tasks/t0029_template_cleanup_pyd/review_code.md",
  "docs/tasks/t0029_template_cleanup_pyd/review_test.md",
  "docs/tasks/t0029_template_cleanup_pyd/task.md",
  "docs/tasks/t0030_current_docs_consistency/handoff.json",
  "docs/tasks/t0030_current_docs_consistency/progress.md",
  "docs/tasks/t0030_current_docs_consistency/review_code.md",
  "docs/tasks/t0030_current_docs_consistency/review_test.md",
  "docs/tasks/t0030_current_docs_consistency/task.md",
  "docs/tasks/t0031_ble_hid_executor/handoff.json",
  "docs/tasks/t0031_ble_hid_executor/progress.md",
  "docs/tasks/t0031_ble_hid_executor/review_code.md",
  "docs/tasks/t0031_ble_hid_executor/review_test.md",
  "docs/tasks/t0031_ble_hid_executor/task.md",
  "docs/tasks/t0032_rel_mouse_auto_move/handoff.json",
  "docs/tasks/t0032_rel_mouse_auto_move/progress.md",
  "docs/tasks/t0032_rel_mouse_auto_move/review_code.md",
  "docs/tasks/t0032_rel_mouse_auto_move/review_test.md",
  "docs/tasks/t0032_rel_mouse_auto_move/task.md",
  "docs/tasks/t0033_esp32_dual_hid_gatt_control/handoff.json",
  "docs/tasks/t0033_esp32_dual_hid_gatt_control/progress.md",
  "docs/tasks/t0033_esp32_dual_hid_gatt_control/review_code.md",
  "docs/tasks/t0033_esp32_dual_hid_gatt_control/review_test.md",
  "docs/tasks/t0033_esp32_dual_hid_gatt_control/task.md",
  "docs/tasks/t0034_esp32_mic_wake_ble_audio/handoff.json",
  "docs/tasks/t0034_esp32_mic_wake_ble_audio/progress.md",
  "docs/tasks/t0034_esp32_mic_wake_ble_audio/review_code.md",
  "docs/tasks/t0034_esp32_mic_wake_ble_audio/review_test.md",
  "docs/tasks/t0034_esp32_mic_wake_ble_audio/task.md",
  "docs/tasks/t0035_app_wake_auto_standby/handoff.json",
  "docs/tasks/t0035_app_wake_auto_standby/progress.md",
  "docs/tasks/t0035_app_wake_auto_standby/review_code.md",
  "docs/tasks/t0035_app_wake_auto_standby/review_test.md",
  "docs/tasks/t0035_app_wake_auto_standby/task.md",
  "docs/tasks/t0036_app_ble_hid_input_bridge/handoff.json",
  "docs/tasks/t0036_app_ble_hid_input_bridge/progress.md",
  "docs/tasks/t0036_app_ble_hid_input_bridge/review_code.md",
  "docs/tasks/t0036_app_ble_hid_input_bridge/review_test.md",
  "docs/tasks/t0036_app_ble_hid_input_bridge/task.md",
  "docs/tasks/t0037_app_voice_asr_tts/handoff.json",
  "docs/tasks/t0037_app_voice_asr_tts/progress.md",
  "docs/tasks/t0037_app_voice_asr_tts/review_code.md",
  "docs/tasks/t0037_app_voice_asr_tts/review_test.md",
  "docs/tasks/t0037_app_voice_asr_tts/task.md",
  "docs/tasks/t0038_app_local_agent_orchestrator/handoff.json",
  "docs/tasks/t0038_app_local_agent_orchestrator/progress.md",
  "docs/tasks/t0038_app_local_agent_orchestrator/review_code.md",
  "docs/tasks/t0038_app_local_agent_orchestrator/review_test.md",
  "docs/tasks/t0038_app_local_agent_orchestrator/task.md",
  "docs/tasks/t0039_esp32_unified_firmware_wakewords/handoff.json",
  "docs/tasks/t0039_esp32_unified_firmware_wakewords/progress.md",
  "docs/tasks/t0039_esp32_unified_firmware_wakewords/review_code.md",
  "docs/tasks/t0039_esp32_unified_firmware_wakewords/review_test.md",
  "docs/tasks/t0039_esp32_unified_firmware_wakewords/task.md",
  "docs/tasks/t0040_ble_abs_touch_hid_fallback/handoff.json",
  "docs/tasks/t0040_ble_abs_touch_hid_fallback/progress.md",
  "docs/tasks/t0040_ble_abs_touch_hid_fallback/review_code.md",
  "docs/tasks/t0040_ble_abs_touch_hid_fallback/review_test.md",
  "docs/tasks/t0040_ble_abs_touch_hid_fallback/task.md",
  "docs/tasks/t0041_app_standalone_ondemand_capture/handoff.json",
  "docs/tasks/t0041_app_standalone_ondemand_capture/progress.md",
  "docs/tasks/t0041_app_standalone_ondemand_capture/review_code.md",
  "docs/tasks/t0041_app_standalone_ondemand_capture/review_test.md",
  "docs/tasks/t0041_app_standalone_ondemand_capture/task.md",
  "docs/tasks/t0042_app_voice_dialog_and_scope_modes/handoff.json",
  "docs/tasks/t0042_app_voice_dialog_and_scope_modes/progress.md",
  "docs/tasks/t0042_app_voice_dialog_and_scope_modes/review_code.md",
  "docs/tasks/t0042_app_voice_dialog_and_scope_modes/review_test.md",
  "docs/tasks/t0042_app_voice_dialog_and_scope_modes/task.md",
  "docs/tasks/t0043_esp32_mouse_only_default_hid/handoff.json",
  "docs/tasks/t0043_esp32_mouse_only_default_hid/progress.md",
  "docs/tasks/t0043_esp32_mouse_only_default_hid/review_code.md",
  "docs/tasks/t0043_esp32_mouse_only_default_hid/review_test.md",
  "docs/tasks/t0043_esp32_mouse_only_default_hid/task.md",
  "docs/tasks/t0044_app_keyboardless_text_input/handoff.json",
  "docs/tasks/t0044_app_keyboardless_text_input/progress.md",
  "docs/tasks/t0044_app_keyboardless_text_input/review_code.md",
  "docs/tasks/t0044_app_keyboardless_text_input/review_test.md",
  "docs/tasks/t0044_app_keyboardless_text_input/task.md",
  "docs/tasks/t0045_encrypted_agent_storage/handoff.json",
  "docs/tasks/t0045_encrypted_agent_storage/progress.md",
  "docs/tasks/t0045_encrypted_agent_storage/review_code.md",
  "docs/tasks/t0045_encrypted_agent_storage/review_test.md",
  "docs/tasks/t0045_encrypted_agent_storage/task.md",
  "docs/tasks/t0046_standalone_runtime_boundaries/handoff.json",
  "docs/tasks/t0046_standalone_runtime_boundaries/progress.md",
  "docs/tasks/t0046_standalone_runtime_boundaries/review_code.md",
  "docs/tasks/t0046_standalone_runtime_boundaries/review_test.md",
  "docs/tasks/t0046_standalone_runtime_boundaries/task.md",
  "docs/tasks/t0047_unified_hid_contract/handoff.json",
  "docs/tasks/t0047_unified_hid_contract/progress.md",
  "docs/tasks/t0047_unified_hid_contract/review_code.md",
  "docs/tasks/t0047_unified_hid_contract/review_test.md",
  "docs/tasks/t0047_unified_hid_contract/task.md",
  "docs/tasks/t0048_mac_regression_boundaries/handoff.json",
  "docs/tasks/t0048_mac_regression_boundaries/progress.md",
  "docs/tasks/t0048_mac_regression_boundaries/review_code.md",
  "docs/tasks/t0048_mac_regression_boundaries/review_test.md",
  "docs/tasks/t0048_mac_regression_boundaries/task.md",
  "docs/tasks/t0049_development_rules_review_closeout/handoff.json",
  "docs/tasks/t0049_development_rules_review_closeout/progress.md",
  "docs/tasks/t0049_development_rules_review_closeout/review_general.md",
  "docs/tasks/t0049_development_rules_review_closeout/task.md",
  "docs/tasks/t0050_esp32_ble_pairing_window/handoff.json",
  "docs/tasks/t0050_esp32_ble_pairing_window/progress.md",
  "docs/tasks/t0050_esp32_ble_pairing_window/review_code.md",
  "docs/tasks/t0050_esp32_ble_pairing_window/review_test.md",
  "docs/tasks/t0050_esp32_ble_pairing_window/task.md",
  "docs/tasks/t0051_agent_superapp_guardrails_and_presend/handoff.json",
  "docs/tasks/t0051_agent_superapp_guardrails_and_presend/progress.md",
  "docs/tasks/t0051_agent_superapp_guardrails_and_presend/review_code.md",
  "docs/tasks/t0051_agent_superapp_guardrails_and_presend/review_test.md",
  "docs/tasks/t0051_agent_superapp_guardrails_and_presend/task.md",
  "docs/tasks/t0052_agent_fast_capture_and_action_chaining/handoff.json",
  "docs/tasks/t0052_agent_fast_capture_and_action_chaining/progress.md",
  "docs/tasks/t0052_agent_fast_capture_and_action_chaining/review_code.md",
  "docs/tasks/t0052_agent_fast_capture_and_action_chaining/review_test.md",
  "docs/tasks/t0052_agent_fast_capture_and_action_chaining/task.md",
  "docs/tasks/t0053_agent_task_notebook_and_collection/handoff.json",
  "docs/tasks/t0053_agent_task_notebook_and_collection/progress.md",
  "docs/tasks/t0053_agent_task_notebook_and_collection/review_code.md",
  "docs/tasks/t0053_agent_task_notebook_and_collection/review_test.md",
  "docs/tasks/t0053_agent_task_notebook_and_collection/task.md",
  "docs/tasks/t0054_app_readiness_checkup_and_quick_fix/handoff.json",
  "docs/tasks/t0054_app_readiness_checkup_and_quick_fix/progress.md",
  "docs/tasks/t0054_app_readiness_checkup_and_quick_fix/review_general.md",
  "docs/tasks/t0054_app_readiness_checkup_and_quick_fix/task.md",
  "docs/tasks/t0055_usb_hid_touchscreen_descriptor/handoff.json",
  "docs/tasks/t0055_usb_hid_touchscreen_descriptor/progress.md",
  "docs/tasks/t0055_usb_hid_touchscreen_descriptor/review_code.md",
  "docs/tasks/t0055_usb_hid_touchscreen_descriptor/review_test.md",
  "docs/tasks/t0055_usb_hid_touchscreen_descriptor/task.md",
  "docs/tasks/t0056_ble_ota_firmware_upgrade/handoff.json",
  "docs/tasks/t0056_ble_ota_firmware_upgrade/progress.md",
  "docs/tasks/t0056_ble_ota_firmware_upgrade/review_code.md",
  "docs/tasks/t0056_ble_ota_firmware_upgrade/review_test.md",
  "docs/tasks/t0056_ble_ota_firmware_upgrade/task.md",
  "docs/tasks/t0057_harness_observation_triage_and_indexed_view/handoff.json",
  "docs/tasks/t0057_harness_observation_triage_and_indexed_view/progress.md",
  "docs/tasks/t0057_harness_observation_triage_and_indexed_view/review_code.md",
  "docs/tasks/t0057_harness_observation_triage_and_indexed_view/review_test.md",
  "docs/tasks/t0057_harness_observation_triage_and_indexed_view/task.md",
  "docs/tasks/t0058_harness_semantic_actions_and_honest_receipts/handoff.json",
  "docs/tasks/t0058_harness_semantic_actions_and_honest_receipts/progress.md",
  "docs/tasks/t0058_harness_semantic_actions_and_honest_receipts/review_code.md",
  "docs/tasks/t0058_harness_semantic_actions_and_honest_receipts/review_test.md",
  "docs/tasks/t0058_harness_semantic_actions_and_honest_receipts/task.md",
  "docs/tasks/t0059_harness_step_memory_and_anti_repeat_control/handoff.json",
  "docs/tasks/t0059_harness_step_memory_and_anti_repeat_control/progress.md",
  "docs/tasks/t0059_harness_step_memory_and_anti_repeat_control/review_code.md",
  "docs/tasks/t0059_harness_step_memory_and_anti_repeat_control/review_test.md",
  "docs/tasks/t0059_harness_step_memory_and_anti_repeat_control/task.md",
  "docs/tasks/t0060_harness_parameterized_flow_benchmark/handoff.json",
  "docs/tasks/t0060_harness_parameterized_flow_benchmark/progress.md",
  "docs/tasks/t0060_harness_parameterized_flow_benchmark/review_code.md",
  "docs/tasks/t0060_harness_parameterized_flow_benchmark/review_test.md",
  "docs/tasks/t0060_harness_parameterized_flow_benchmark/task.md",
  "docs/tasks/t0061_firmware_tap_hold_duration_stabilization/handoff.json",
  "docs/tasks/t0061_firmware_tap_hold_duration_stabilization/progress.md",
  "docs/tasks/t0061_firmware_tap_hold_duration_stabilization/review_code.md",
  "docs/tasks/t0061_firmware_tap_hold_duration_stabilization/review_test.md",
  "docs/tasks/t0061_firmware_tap_hold_duration_stabilization/task.md",
  "docs/tasks/t0062_app_unit_test_boundaries/handoff.json",
  "docs/tasks/t0062_app_unit_test_boundaries/progress.md",
  "docs/tasks/t0062_app_unit_test_boundaries/task.md",
  "docs/tasks/t0063_hid_session_release/progress.md",
  "docs/tasks/t0063_hid_session_release/task.md",
  "docs/tasks/t0064_screen_share_launch_consent/progress.md",
  "docs/tasks/t0064_screen_share_launch_consent/task.md",
  "docs/tasks/t0065_agent_action_scope/progress.md",
  "docs/tasks/t0065_agent_action_scope/task.md",
  "docs/tasks/t0066_agent_observation_freshness/progress.md",
  "docs/tasks/t0066_agent_observation_freshness/task.md",
  "docs/tasks/t0067_active_window_observation/progress.md",
  "docs/tasks/t0067_active_window_observation/task.md",
  "docs/tasks/t0068_receiver_tls_accept/progress.md",
  "docs/tasks/t0068_receiver_tls_accept/task.md",
  "docs/tasks/t0069_hid_command_integrity/progress.md",
  "docs/tasks/t0069_hid_command_integrity/task.md",
  "docs/tasks/t0070_relative_hid_move_budget/progress.md",
  "docs/tasks/t0070_relative_hid_move_budget/task.md",
  "docs/tasks/t0071_hid_swipe_duration/progress.md",
  "docs/tasks/t0071_hid_swipe_duration/task.md",
  "docs/tasks/t0072_absolute_hid_horizontal_scroll/progress.md",
  "docs/tasks/t0072_absolute_hid_horizontal_scroll/task.md",
  "docs/tasks/t0073_relative_hid_agent_support/progress.md",
  "docs/tasks/t0073_relative_hid_agent_support/task.md",
  "docs/tasks/t0074_hid_cli_raw_dispatch/progress.md",
  "docs/tasks/t0074_hid_cli_raw_dispatch/task.md",
  "docs/tasks/t0075_capture_bitmap_cancellation/progress.md",
  "docs/tasks/t0075_capture_bitmap_cancellation/task.md",
  "docs/tasks/t0076_testapp_broadcast_access/progress.md",
  "docs/tasks/t0076_testapp_broadcast_access/task.md",
  "docs/tasks/t0077_advanced_list_filtered_state/progress.md",
  "docs/tasks/t0077_advanced_list_filtered_state/task.md",
  "docs/tasks/t0078_canvas_gesture_finalization/progress.md",
  "docs/tasks/t0078_canvas_gesture_finalization/task.md",
  "docs/tasks/t0079_model_regression_oracle/progress.md",
  "docs/tasks/t0079_model_regression_oracle/task.md"
]
```
