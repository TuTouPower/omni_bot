# bundle_local_docs_tasks_late

## responsibilities

- t0080-t0143共64个任务目录226文件（约17371行）：task.md 64、progress.md 64、handoff.json 41、review_code.md 21、review_test.md 21、证据README 2、t0129 dumpsys文本3、t0133 probe文本1与UI转储xml 3、t0135证据json 6
- 状态分布：done 41（standard 21、direct 20）、dropped 16（combined/obsolete转办）、parked 6（用户明确暂搁）、draft 1（t0143缺陷草稿，背景五项已填、无契约区）
- 内容覆盖模板清理与设备回归迁移、BLE HID/OTA补测、端侧运行时拆分、风险接管分级、运行日志留存、开放API与风险开关、双外设形态、移除Mac共享、VLM预设与多配置、开放API加固、固件移除收尾等近期主题

## interfaces

- 状态权威在progress.md front matter；41个done任务的handoff.json tid/status与progress逐一一致，dropped/parked任务无handoff与状态相符
- 21个standard done任务均有AC-NNNN且全部勾选、无未勾选；20个direct done任务无AC系模板draft/直修形态明文约定（禁止事后伪造契约区），不计为缺口
- 21个standard任务的review_code/review_test以文件内最后一处verdict计均为PASS，无终判FAIL残留
- 现行规格standalone_voice_assistant.md front matter tasks清单登记的21个standard done任务与本单元progress清单一致，无缺登记

## dependencies

- follow-up链主干：t0114->t0115、t0118->t0129、t0119->t0130、t0120->t0136->t0140、t0122->t0134、t0123->t0132、t0125->t0135->t0142、t0126->t0139、t0127->t0138、t0128->t0137、t0131->t0133
- 现行blueprint/architecture.md、domain.md、testing.md、spec与README引用本单元t0114/t0118-t0140多项结论；其中VLM模板口径与最终代码冲突见f_docstasks_l_02，README接麦口径见f_docstasks_l_08
- 外部证据锚点含.scratch临时区、已删除的Mac侧脚本与gitignore的模型/固件资产；现行代码对照抽样确认删除端点404、Wi-Fi端点过滤、mic_probe/button_stop与内置固件清单版本等回执与代码相符

## flows

- 草稿形态（dropped/parked/done-direct）仅背景区 -> 标准形态补契约区与AC -> review多轮追加（中途FAIL保留、终轮PASS）-> finish生成handoff.json并置done
- 证据沉淀流演进：早期.scratch临时证据（t0118）-> t0129/t0133/t0135将脱敏dumpsys、UI转储、observation与任务json入仓device_evidence/evidence目录

## constraints

- 历史回执以当时代码为准：包名更名、Mac脚本删除、firmware/模型资产gitignore导致的路径失效多为已完成迁移，不逐条计为现行死链；仅同形合并报告仓内不可复现的证据锚点与现行引用错误
- 敏感信息扫描只报位置与类型不复制原文；git SHA等40位十六进制为提交锚点不计为秘密，dumpsys中token=命中经核对为Binder指针
- deploy AC豁免（t0119取消口令子项、t0127双形态实物）均有用户豁免记录与trust_prior复核留痕，豁免本身不计为finding，仅其遗留登记缺口计为f_docstasks_l_04

## decisions

- 16个dropped任务以combined转办至t0023-t0031、t0123、t0127等或obsolete由后续架构取代，progress note均为闭环依据
- 6个parked任务（t0105、t0106、t0111、t0112、t0113、t0121）note一致为用户暂搁、待产品化或核心能力后推进
- t0135监听面决策（保持0.0.0.0绑定、推荐地址只选Wi-Fi类、删除日志清空端点）与现行决策文档及open_api_controller/endpoints代码一致，本单元未发现与该决策冲突的存档结论

## evidence

- 脚本逐文件读取224文件并分类核对：front matter状态、handoff一致性、AC数量与勾选、review终轮verdict、follow-up链、相对链接与反引号路径存在性抽样（约1477处引用、41个现不存在路径，主因已删脚本/.scratch/gitignore资产）
- 安全正则扫描覆盖邮箱、Bearer、sk-、私钥头、JWT、口令/token赋值、MAC、adb序列号、局域网IP与长数字订单号：未发现真实凭据、邮箱或口令明文；设备标识与采购交易信息命中见f_docstasks_l_01（仅报位置与类型）
- t0135证据目录与t0133证据已脱敏：health的401/200对照、observation的secure_frame、任务202->finished、删除端点404均与README声明及现行代码相符，无Token原文落盘
- 二进制引用核对：t0129/t0133/t0135证据png/jpg共8个在git中跟踪但不在review_plan文件清单内；已核存在性与引用一致性并抽查3张内容截图（测试App页面/徽章/模型列表，无密钥画面）与图片元数据（无GPS/设备串），f_docstasks_l_05另记一处文件名错误引用
- 代码对照抽样：vlm_profile三模板与仅Go发送会话头（f_docstasks_l_02）、open_api已删端点显式404与端点接口过滤、firmware mic字段与button_stop通知、内置固件清单0.5.0与固件版本宏一致

## uncertainties

- 方法披露：224文件以脚本逐文件读取并核对类型、front matter、状态一致性、AC、引用与敏感模式，同形问题合并为一条并列代表位置；约1.7万行正文未逐字人工通读，语义冲突以近期任务（t0125-t0140）与现行README/blueprint/spec/代码抽样对照判定，非全量语义审计
- 8个png/jpg证据二进制不在review_plan files内（计划排除二进制），仅核对存在性、引用、元数据并抽查3张内容，未逐像素全审其余5张
- 未运行Gradle/pytest等测试（只读静态审阅）：done回执的测试结论以review终判、handoff文本与代码存在性抽样核对，未独立重跑验证；GitHub远端可见性未联网确认，按公开MIT仓口径评估隐私暴露，历史清理可行性未验证
- depends_on在t0115等个案与正文前置描述方向不完全一致，调度语义未以task.py逐条复核，证据不足不计为finding
- t0116/t0117的handoff黑盒记为待联合真机核验，后续t0118/t0119真机安装是否闭环该两项，存档内无显式关闭记录，未单列finding
- parked的t0112（不可逆把关）、t0113（自身界面隔离）、t0121（App更新提示）与后续done任务存在部分范围重叠，重叠边界依各任务范围声明判定，未逐项裁定其应转dropped或可直接promote

## Findings

- [Medium][90] docs/tasks/t0092_ble_home_notify_overflow/task.md:17 — 公开仓历史存档明文残留持久设备标识、内网地址与个人采购交易信息

    - ID: f_docstasks_l_01; verification: static
    - Evidence: ESP32芯片MAC地址（17字符）：docs/tasks/t0092_ble_home_notify_overflow/task.md:17、docs/tasks/t0118_ble_hogp_reconnect_and_hid_readiness_split/progress.md:96; 手机adb设备序列号（adb-前缀长标识）：t0120_risk_handoff_agent_prompt/handoff.json:11与progress.md:38/74、t0122_app_runtime_log_and_screenshot_retention/progress.md:84、t0125_open_api_and_risk_guard_toggle/progress.md:36、t0127_dual_peripheral_mic_and_micless/progress.md:37、t0128_remove_mac_screen_sharing_debug_entry/progress.md:37、t0131_multi_vlm_profiles_and_multimodal_probe/progress.md:81（仅报位置与类型，未复制原文）; 局域网IP与端口：t0130_vlm_provider_presets_opencode_go_deepseek/task.md:6本机代理地址、t0133_vlm_probe_cancel_and_profile_edit_ui_coverage/progress.md:37回放服务器地址、device_evidence/ui_editor_existing.xml:1与ui_vlm_editor_filled2.xml:1的UI转储文本属性; 个人采购交易信息：t0095_t034_device_audio_verify/task.md:17同行并列长数字订单号、店铺名、实付价格、发货地与预计送达日；t0096_app_voice_device_verification/task.md:17、t0098_t038_offline_mac_free_agent_verify/task.md:17同类店铺与价格上下文; t0129三份dumpsys中bluetoothAddress已替换为占位（如dumpsys_input_after_on.txt:25），但同文件:21等处Descriptor仍为40位十六进制硬件描述符多处保留，脱敏口径不一致；同文件token=命中经核对为Binder指针而非凭据; 对照组证明已有脱敏惯例：t0129 progress.md:36序列号已写占位符、t0135 evidence/README.md:6声明Token与设备地址已替换；正则扫描未发现真实Bearer/sk-/私钥/JWT/邮箱/口令赋值
    - Impact: 仓库为GitHub公开MIT仓，持久MAC、设备序列号、订单号与内网地址随当前文件和Git历史公开，可被聚合用于设备指纹追踪、定向社工与内网定位；仅改工作树不清除历史暴露面
    - Fix: 将上述位置统一替换为<redacted-device>/<redacted-ip>/<redacted-order>等占位，dumpsys Descriptor一并处理或写明非标识依据；评估Git历史清理并在安全说明中登记不可轮换标识的残余暴露面

- [Medium][90] docs/tasks/t0131_multi_vlm_profiles_and_multimodal_probe/task.md:31 — VLM模板与会话头契约双口径并存，现行blueprint/spec引用了与最终代码不符的t0131口径

    - ID: f_docstasks_l_02; verification: static
    - Evidence: t0131 task.md:31声明仅DeepSeek官方与自定义两类模板、VlmClient与探测器统一发送稳定x-opencode-session头，AC-0001（:55）重复该口径且已勾选; t0130 task.md:12/:38则登记OpenCode Go/DeepSeek官方/自定义三provider且非Go不发送Go专属会话头，两份done契约互斥; 现行docs/blueprint/architecture.md:55、docs/blueprint/domain.md:27、docs/specs/standalone_voice_assistant.md:46沿用两模板+统一会话头表述; 现行代码src/app/src/main/java/com/aiou/agent/agent/vlm_profile.kt:11-13含OPENCODE_GO第三模板，vlm_client.kt:39与vlm_probe.kt:243均为includeSession=profile.isOpenCodeGo()，即仅Go配置发送会话头
    - Impact: 按现行文档排查MissingSessionID或删改模板时会误判DeepSeek/自定义请求头、误删Go预设，长期文档与实现持续漂移
    - Fix: 以最终代码为准订正architecture/domain/spec的模板清单为三类、会话头改为仅OpenCode Go配置发送（User-Agent统一），并在t0131背景加superseded注记指向t0130最终形态

- [Low][90] docs/tasks/t0136_risk_handoff_classification_edges/handoff.json:12 — 四个done任务的handoff与progress收尾review字段停留在中间轮次，与最终PASS回执矛盾

    - ID: f_docstasks_l_03; verification: static
    - Evidence: t0136 handoff.json:12与progress.md:75称实施侧未派review、未finish、未提交，但progress status=done且review_code.md终轮verdict（:152）与review_test.md终轮verdict（:127）均为PASS; 同形：t0120 handoff.json:12记Round 2复核中、t0122 handoff.json:12记test待Round 3复核、t0128 handoff.json:12记Round 3复核中，三者review文件终轮verdict均为PASS且status均为done
    - Impact: 单读handoff或progress收尾者会误判任务未交付、评审挂起，与状态权威及最终review回执矛盾，削弱回执可审计性
    - Fix: 收尾report的review字段在finish后追加轮次时同步刷新，或由handoff生成逻辑以review文件终轮verdict为准重写；存量四处加订正注记指向终轮PASS

- [Low][85] docs/tasks/t0127_dual_peripheral_mic_and_micless/progress.md:123 — 两项done收尾遗留只写建议后续处理、未登记follow-up tid

    - ID: f_docstasks_l_04; verification: static
    - Evidence: t0127 progress.md:123收尾遗留记AC-0004双实物形态与烧录新固件后真机复验，其handoff follow_up_tasks仅t0138（路由文案与协议清理），无设备验收承接任务; t0128 progress.md:83收尾遗留记--seed 20261209触发端侧密码框风险停手、建议独立task复核，其handoff follow_up_tasks仅t0137（死代码与测试缺口）; t0129-t0142存档与现行testing.md中未见该seed复核或双形态实物复验的登记；两处收尾模板本身要求遗留只写tid引用
    - Impact: 已豁免的deploy实测与种子回归停手两项残余风险无承接任务，后续排期无法按follow-up链发现，易长期悬空
    - Fix: 为两项遗留各立draft任务并回填t0127/t0128的follow_up_tasks与progress遗留引用，或明确标注不再追踪的理由与风险接受记录

- [Low][85] docs/tasks/t0133_vlm_probe_cancel_and_profile_edit_ui_coverage/progress.md:37 — t0133真机留证自述切换默认输入法绕过英文注入边界，且同行证据文件名错误

    - ID: f_docstasks_l_05; verification: static
    - Evidence: AGENTS.md真机边界要求英文任务按词输入并回读、中文任务不得通过切换系统输入法绕行，用户输入法设置未经同意不得擅改; t0133 progress.md:37自述临时切换搜狗英文模式逐字段输入、完成后还原微信输入法；review_test.md:35指出输入法还原仅见实施侧自述、无证据文件，终轮后仍未见settings回读证据入仓; 同行引用回放日志为probe_server.log，实际入仓文件为device_evidence/probe_server.txt（device_evidence/README.md:9亦作.txt），按.log查找落空
    - Impact: 后续真机操作可能照此例切换默认输入法；还原无仓内证据不可审计，错误文件名使回放日志证据链断一环（已自述还原、对象为临时探针配置，故low）
    - Fix: 存档勘误日志文件名为.txt；后续英文输入按AGENTS按词注入或请用户输入，确需切换输入法须事前取得同意并将切换/还原的settings回读入仓

- [Low][85] docs/tasks/t0118_ble_hogp_reconnect_and_hid_readiness_split/progress.md:96 — t0118 deploy验收证据仅存.scratch临时区，仓内不可复现

    - ID: f_docstasks_l_06; verification: static
    - Evidence: t0118 progress.md:96/:102将HOGP与input的dumpsys摘要、任务截图保存在.scratch/t0118_device_verify/，review_code.md:82据此判AC-0005 TICK-VALID（trust_prior，无法离线独立复验）; .scratch为gitignore临时草稿区且默认可清理，当前工作树该目录不存在、git ls-files无入仓副本; 对照t0129/t0133/t0135已将脱敏dumpsys、UI转储与observation等证据入仓device_evidence/evidence目录，t0118未采用同一入仓模式
    - Impact: 该任务真机验收证据随临时区清理即不可恢复，后续追溯HOGP终态与分裂态结论只能依赖prose自述
    - Fix: 将t0118终态dumpsys摘录与任务截图脱敏后补入该任务device_evidence并在progress链接，或在收尾报告明确登记证据已不可复现与trust_prior边界

- [Low][90] docs/tasks/t0141_handoff_stale_branch_gate_failure/task.md:5 — t0141 dropped存档的task.md保留未填模板占位符，收口依据只在progress note

    - ID: f_docstasks_l_07; verification: static
    - Evidence: t0141 task.md:5-9的现象/影响/根因/测试缺口/线索五项均为{中文模板占位符}原文，无实际内容; 真实登记内容仅见progress.md:19的note与:32的dropped记录（handoff分支失效与Phase2刷新收口），status=dropped/obsolete; 脚本扫描63个task.md：除代码语法花括号外，仅此一例保留中文模板占位符
    - Impact: 单读task.md无法得知该条目为何创建与为何作废，与同批dropped任务以正文+note双处留痕的惯例不一致
    - Fix: 将note中的现象、影响、根因与测试缺口回填task.md背景五项，或显式标注未填写原因，使作废依据在spec本体自洽

- [Low][80] README.md:105 — README仍称INMP441待到货后补验并引用已dropped的t0095，与后续到货调通记录矛盾

    - ID: f_docstasks_l_08; verification: static
    - Evidence: README.md:105称接麦后声学唤醒、收音清晰度与录音并发待INMP441到货后补验，并以docs/tasks/t0095_t034_device_audio_verify/task.md为出处; t0095 progress.md:20的note记dropped(combined)合并入t0127：重购INMP441已随t0119真机调通离线识别；t0119 handoff黑盒记最终APK经外设麦克风离线转写并完成任务; 边界：唤醒触发率与双形态并发的剩余实测在t0127 AC-0004豁免后仍属遗留（见f_docstasks_l_04），问题在待到货的事实表述与引用已作废任务，而非剩余子项本身
    - Impact: 接手者会重复采购/等待已到货硬件，或误判接麦链路从未调通；引用dropped任务作现行出处亦不符合状态权威
    - Fix: 将README.md:105改述为麦克风已到货并随t0119调通、剩余触发率与双形态并发实测未验，并改引t0127 AC-0004豁免记录与遗留登记

## views

```json
{
  "security": {
    "status": "completed",
    "reviewer": "subagent_local_docs_late"
  },
  "correctness": {
    "status": "not_applicable",
    "reviewer": "subagent_local_docs_late",
    "reason": "本单元为历史task存档文本而非可执行代码；被现行文档引用的过时结论按例外计入contracts/documentation finding（f_docstasks_l_02、f_docstasks_l_08），其余正确性视角不适用"
  },
  "contracts": {
    "status": "not_applicable",
    "reviewer": "subagent_local_docs_late",
    "reason": "存档契约区为历史时点规格而非现行接口契约；与现行blueprint/spec/代码冲突的过时结论记为f_docstasks_l_02，未发现存档内现行有效契约被本单元错误定义"
  },
  "performance": {
    "status": "not_applicable",
    "reviewer": "subagent_local_docs_late",
    "reason": "存档文本无可执行逻辑、查询或IO路径，性能与资源视角不适用"
  },
  "design": {
    "status": "not_applicable",
    "reviewer": "subagent_local_docs_late",
    "reason": "存档文本非代码架构；重复、死链、孤儿遗留与模板残留等结构问题以documentation/security视角覆盖"
  },
  "robustness": {
    "status": "not_applicable",
    "reviewer": "subagent_local_docs_late",
    "reason": "存档文本无错误处理、容错或运行时可观测路径，健壮性视角不适用"
  },
  "tests": {
    "status": "not_applicable",
    "reviewer": "subagent_local_docs_late",
    "reason": "本单元仅记录历史测试与review结论，未重跑任何测试；done回执与review终判的文本一致性问题记为f_docstasks_l_03，证据可复现性问题记为f_docstasks_l_06"
  },
  "documentation": {
    "status": "completed",
    "reviewer": "subagent_local_docs_late"
  }
}
```

## files_reviewed

```json
[
  "docs/tasks/t0080_device_regression_assertions/progress.md",
  "docs/tasks/t0080_device_regression_assertions/task.md",
  "docs/tasks/t0081_device_regression_empty_filter/progress.md",
  "docs/tasks/t0081_device_regression_empty_filter/task.md",
  "docs/tasks/t0082_android_unit_test_gate/progress.md",
  "docs/tasks/t0082_android_unit_test_gate/task.md",
  "docs/tasks/t0083_agent_regression_error_summary/progress.md",
  "docs/tasks/t0083_agent_regression_error_summary/task.md",
  "docs/tasks/t0084_agent_startup_resource_cleanup/progress.md",
  "docs/tasks/t0084_agent_startup_resource_cleanup/task.md",
  "docs/tasks/t0085_agent_cli_max_steps_exit/progress.md",
  "docs/tasks/t0085_agent_cli_max_steps_exit/task.md",
  "docs/tasks/t0086_template_cleanup_pyd/handoff.json",
  "docs/tasks/t0086_template_cleanup_pyd/progress.md",
  "docs/tasks/t0086_template_cleanup_pyd/task.md",
  "docs/tasks/t0087_current_docs_consistency/progress.md",
  "docs/tasks/t0087_current_docs_consistency/task.md",
  "docs/tasks/t0088_observation_error_detail_test/handoff.json",
  "docs/tasks/t0088_observation_error_detail_test/progress.md",
  "docs/tasks/t0088_observation_error_detail_test/task.md",
  "docs/tasks/t0089_agent_runtime_split/handoff.json",
  "docs/tasks/t0089_agent_runtime_split/progress.md",
  "docs/tasks/t0089_agent_runtime_split/task.md",
  "docs/tasks/t0090_template_cleanup_pyo_coverage/handoff.json",
  "docs/tasks/t0090_template_cleanup_pyo_coverage/progress.md",
  "docs/tasks/t0090_template_cleanup_pyo_coverage/task.md",
  "docs/tasks/t0091_ble_hid_executor/progress.md",
  "docs/tasks/t0091_ble_hid_executor/task.md",
  "docs/tasks/t0092_ble_home_notify_overflow/handoff.json",
  "docs/tasks/t0092_ble_home_notify_overflow/progress.md",
  "docs/tasks/t0092_ble_home_notify_overflow/task.md",
  "docs/tasks/t0093_app_wake_device_verification/progress.md",
  "docs/tasks/t0093_app_wake_device_verification/task.md",
  "docs/tasks/t0094_t033_dual_mode_device_verify/progress.md",
  "docs/tasks/t0094_t033_dual_mode_device_verify/task.md",
  "docs/tasks/t0095_t034_device_audio_verify/progress.md",
  "docs/tasks/t0095_t034_device_audio_verify/task.md",
  "docs/tasks/t0096_app_voice_device_verification/progress.md",
  "docs/tasks/t0096_app_voice_device_verification/task.md",
  "docs/tasks/t0097_app_ble_hid_device_verification/progress.md",
  "docs/tasks/t0097_app_ble_hid_device_verification/task.md",
  "docs/tasks/t0098_t038_offline_mac_free_agent_verify/progress.md",
  "docs/tasks/t0098_t038_offline_mac_free_agent_verify/task.md",
  "docs/tasks/t0099_transient_clipboard_task_isolation/handoff.json",
  "docs/tasks/t0099_transient_clipboard_task_isolation/progress.md",
  "docs/tasks/t0099_transient_clipboard_task_isolation/task.md",
  "docs/tasks/t0100_e2e_testapp_ascii_ime_bypass/handoff.json",
  "docs/tasks/t0100_e2e_testapp_ascii_ime_bypass/progress.md",
  "docs/tasks/t0100_e2e_testapp_ascii_ime_bypass/task.md",
  "docs/tasks/t0101_shifted_send_button_reason_assert/handoff.json",
  "docs/tasks/t0101_shifted_send_button_reason_assert/progress.md",
  "docs/tasks/t0101_shifted_send_button_reason_assert/task.md",
  "docs/tasks/t0102_ble_ota_edge_test_gaps/handoff.json",
  "docs/tasks/t0102_ble_ota_edge_test_gaps/progress.md",
  "docs/tasks/t0102_ble_ota_edge_test_gaps/task.md",
  "docs/tasks/t0103_usb_hid_physical_item_reset/handoff.json",
  "docs/tasks/t0103_usb_hid_physical_item_reset/progress.md",
  "docs/tasks/t0103_usb_hid_physical_item_reset/task.md",
  "docs/tasks/t0104_tcp_unpair_ble_session_setup/handoff.json",
  "docs/tasks/t0104_tcp_unpair_ble_session_setup/progress.md",
  "docs/tasks/t0104_tcp_unpair_ble_session_setup/task.md",
  "docs/tasks/t0105_app_knowledge_cards/progress.md",
  "docs/tasks/t0105_app_knowledge_cards/task.md",
  "docs/tasks/t0106_deterministic_skill_macro_replay/progress.md",
  "docs/tasks/t0106_deterministic_skill_macro_replay/task.md",
  "docs/tasks/t0107_tts_reply_invisible_and_unstoppable/handoff.json",
  "docs/tasks/t0107_tts_reply_invisible_and_unstoppable/progress.md",
  "docs/tasks/t0107_tts_reply_invisible_and_unstoppable/task.md",
  "docs/tasks/t0108_voice_input_crash_without_mic/handoff.json",
  "docs/tasks/t0108_voice_input_crash_without_mic/progress.md",
  "docs/tasks/t0108_voice_input_crash_without_mic/task.md",
  "docs/tasks/t0109_seamless_auto_recover_and_reconnect/handoff.json",
  "docs/tasks/t0109_seamless_auto_recover_and_reconnect/progress.md",
  "docs/tasks/t0109_seamless_auto_recover_and_reconnect/task.md",
  "docs/tasks/t0110_swipe_pulls_down_notification_shade/handoff.json",
  "docs/tasks/t0110_swipe_pulls_down_notification_shade/progress.md",
  "docs/tasks/t0110_swipe_pulls_down_notification_shade/task.md",
  "docs/tasks/t0111_screen_prompt_injection_fence/progress.md",
  "docs/tasks/t0111_screen_prompt_injection_fence/task.md",
  "docs/tasks/t0112_irreversible_action_precheck_gate/progress.md",
  "docs/tasks/t0112_irreversible_action_precheck_gate/task.md",
  "docs/tasks/t0113_self_ui_data_touch_isolation/progress.md",
  "docs/tasks/t0113_self_ui_data_touch_isolation/task.md",
  "docs/tasks/t0114_self_drawn_list_false_bottom_and_premature_finish/handoff.json",
  "docs/tasks/t0114_self_drawn_list_false_bottom_and_premature_finish/progress.md",
  "docs/tasks/t0114_self_drawn_list_false_bottom_and_premature_finish/review_code.md",
  "docs/tasks/t0114_self_drawn_list_false_bottom_and_premature_finish/review_test.md",
  "docs/tasks/t0114_self_drawn_list_false_bottom_and_premature_finish/task.md",
  "docs/tasks/t0115_split_local_agent_runtime_and_chain_finish_readback/handoff.json",
  "docs/tasks/t0115_split_local_agent_runtime_and_chain_finish_readback/progress.md",
  "docs/tasks/t0115_split_local_agent_runtime_and_chain_finish_readback/review_code.md",
  "docs/tasks/t0115_split_local_agent_runtime_and_chain_finish_readback/review_test.md",
  "docs/tasks/t0115_split_local_agent_runtime_and_chain_finish_readback/task.md",
  "docs/tasks/t0116_localize_wake_word_display_names/handoff.json",
  "docs/tasks/t0116_localize_wake_word_display_names/progress.md",
  "docs/tasks/t0116_localize_wake_word_display_names/task.md",
  "docs/tasks/t0117_surface_asr_http_error_diagnostics/handoff.json",
  "docs/tasks/t0117_surface_asr_http_error_diagnostics/progress.md",
  "docs/tasks/t0117_surface_asr_http_error_diagnostics/task.md",
  "docs/tasks/t0118_ble_hogp_reconnect_and_hid_readiness_split/handoff.json",
  "docs/tasks/t0118_ble_hogp_reconnect_and_hid_readiness_split/progress.md",
  "docs/tasks/t0118_ble_hogp_reconnect_and_hid_readiness_split/review_code.md",
  "docs/tasks/t0118_ble_hogp_reconnect_and_hid_readiness_split/review_test.md",
  "docs/tasks/t0118_ble_hogp_reconnect_and_hid_readiness_split/task.md",
  "docs/tasks/t0119_embedded_offline_paraformer_asr/handoff.json",
  "docs/tasks/t0119_embedded_offline_paraformer_asr/progress.md",
  "docs/tasks/t0119_embedded_offline_paraformer_asr/review_code.md",
  "docs/tasks/t0119_embedded_offline_paraformer_asr/review_test.md",
  "docs/tasks/t0119_embedded_offline_paraformer_asr/task.md",
  "docs/tasks/t0120_risk_handoff_agent_prompt/handoff.json",
  "docs/tasks/t0120_risk_handoff_agent_prompt/progress.md",
  "docs/tasks/t0120_risk_handoff_agent_prompt/review_code.md",
  "docs/tasks/t0120_risk_handoff_agent_prompt/review_test.md",
  "docs/tasks/t0120_risk_handoff_agent_prompt/task.md",
  "docs/tasks/t0121_web_firmware_updater_and_app_update_prompt/progress.md",
  "docs/tasks/t0121_web_firmware_updater_and_app_update_prompt/task.md",
  "docs/tasks/t0122_app_runtime_log_and_screenshot_retention/handoff.json",
  "docs/tasks/t0122_app_runtime_log_and_screenshot_retention/progress.md",
  "docs/tasks/t0122_app_runtime_log_and_screenshot_retention/review_code.md",
  "docs/tasks/t0122_app_runtime_log_and_screenshot_retention/review_test.md",
  "docs/tasks/t0122_app_runtime_log_and_screenshot_retention/task.md",
  "docs/tasks/t0123_intra_app_station_picker_triage_and_input/handoff.json",
  "docs/tasks/t0123_intra_app_station_picker_triage_and_input/progress.md",
  "docs/tasks/t0123_intra_app_station_picker_triage_and_input/review_code.md",
  "docs/tasks/t0123_intra_app_station_picker_triage_and_input/review_test.md",
  "docs/tasks/t0123_intra_app_station_picker_triage_and_input/task.md",
  "docs/tasks/t0124_text_input_cascade_readback_and_guardrail_deadlock/progress.md",
  "docs/tasks/t0124_text_input_cascade_readback_and_guardrail_deadlock/task.md",
  "docs/tasks/t0125_open_api_and_risk_guard_toggle/handoff.json",
  "docs/tasks/t0125_open_api_and_risk_guard_toggle/progress.md",
  "docs/tasks/t0125_open_api_and_risk_guard_toggle/review_code.md",
  "docs/tasks/t0125_open_api_and_risk_guard_toggle/review_test.md",
  "docs/tasks/t0125_open_api_and_risk_guard_toggle/task.md",
  "docs/tasks/t0126_bundled_firmware_one_click_ble_ota/handoff.json",
  "docs/tasks/t0126_bundled_firmware_one_click_ble_ota/progress.md",
  "docs/tasks/t0126_bundled_firmware_one_click_ble_ota/review_code.md",
  "docs/tasks/t0126_bundled_firmware_one_click_ble_ota/review_test.md",
  "docs/tasks/t0126_bundled_firmware_one_click_ble_ota/task.md",
  "docs/tasks/t0127_dual_peripheral_mic_and_micless/handoff.json",
  "docs/tasks/t0127_dual_peripheral_mic_and_micless/progress.md",
  "docs/tasks/t0127_dual_peripheral_mic_and_micless/review_code.md",
  "docs/tasks/t0127_dual_peripheral_mic_and_micless/review_test.md",
  "docs/tasks/t0127_dual_peripheral_mic_and_micless/task.md",
  "docs/tasks/t0128_remove_mac_screen_sharing_debug_entry/handoff.json",
  "docs/tasks/t0128_remove_mac_screen_sharing_debug_entry/progress.md",
  "docs/tasks/t0128_remove_mac_screen_sharing_debug_entry/review_code.md",
  "docs/tasks/t0128_remove_mac_screen_sharing_debug_entry/review_test.md",
  "docs/tasks/t0128_remove_mac_screen_sharing_debug_entry/task.md",
  "docs/tasks/t0129_ble_status_notify_and_hogp_wiring_tests/device_evidence/dumpsys_input_after_off.txt",
  "docs/tasks/t0129_ble_status_notify_and_hogp_wiring_tests/device_evidence/dumpsys_input_after_on.txt",
  "docs/tasks/t0129_ble_status_notify_and_hogp_wiring_tests/device_evidence/dumpsys_input_before_off.txt",
  "docs/tasks/t0129_ble_status_notify_and_hogp_wiring_tests/handoff.json",
  "docs/tasks/t0129_ble_status_notify_and_hogp_wiring_tests/progress.md",
  "docs/tasks/t0129_ble_status_notify_and_hogp_wiring_tests/review_code.md",
  "docs/tasks/t0129_ble_status_notify_and_hogp_wiring_tests/review_test.md",
  "docs/tasks/t0129_ble_status_notify_and_hogp_wiring_tests/task.md",
  "docs/tasks/t0130_vlm_provider_presets_opencode_go_deepseek/handoff.json",
  "docs/tasks/t0130_vlm_provider_presets_opencode_go_deepseek/progress.md",
  "docs/tasks/t0130_vlm_provider_presets_opencode_go_deepseek/review_code.md",
  "docs/tasks/t0130_vlm_provider_presets_opencode_go_deepseek/review_test.md",
  "docs/tasks/t0130_vlm_provider_presets_opencode_go_deepseek/task.md",
  "docs/tasks/t0131_multi_vlm_profiles_and_multimodal_probe/handoff.json",
  "docs/tasks/t0131_multi_vlm_profiles_and_multimodal_probe/progress.md",
  "docs/tasks/t0131_multi_vlm_profiles_and_multimodal_probe/review_code.md",
  "docs/tasks/t0131_multi_vlm_profiles_and_multimodal_probe/review_test.md",
  "docs/tasks/t0131_multi_vlm_profiles_and_multimodal_probe/task.md",
  "docs/tasks/t0132_guardrail_labeled_non_submit_release_coverage/handoff.json",
  "docs/tasks/t0132_guardrail_labeled_non_submit_release_coverage/progress.md",
  "docs/tasks/t0132_guardrail_labeled_non_submit_release_coverage/task.md",
  "docs/tasks/t0133_vlm_probe_cancel_and_profile_edit_ui_coverage/device_evidence/README.md",
  "docs/tasks/t0133_vlm_probe_cancel_and_profile_edit_ui_coverage/device_evidence/probe_server.txt",
  "docs/tasks/t0133_vlm_probe_cancel_and_profile_edit_ui_coverage/device_evidence/ui_after_delete.xml",
  "docs/tasks/t0133_vlm_probe_cancel_and_profile_edit_ui_coverage/device_evidence/ui_editor_existing.xml",
  "docs/tasks/t0133_vlm_probe_cancel_and_profile_edit_ui_coverage/device_evidence/ui_vlm_editor_filled2.xml",
  "docs/tasks/t0133_vlm_probe_cancel_and_profile_edit_ui_coverage/handoff.json",
  "docs/tasks/t0133_vlm_probe_cancel_and_profile_edit_ui_coverage/progress.md",
  "docs/tasks/t0133_vlm_probe_cancel_and_profile_edit_ui_coverage/review_code.md",
  "docs/tasks/t0133_vlm_probe_cancel_and_profile_edit_ui_coverage/review_test.md",
  "docs/tasks/t0133_vlm_probe_cancel_and_profile_edit_ui_coverage/task.md",
  "docs/tasks/t0134_runtime_log_terminal_retry_and_zip_refinements/handoff.json",
  "docs/tasks/t0134_runtime_log_terminal_retry_and_zip_refinements/progress.md",
  "docs/tasks/t0134_runtime_log_terminal_retry_and_zip_refinements/review_code.md",
  "docs/tasks/t0134_runtime_log_terminal_retry_and_zip_refinements/review_test.md",
  "docs/tasks/t0134_runtime_log_terminal_retry_and_zip_refinements/task.md",
  "docs/tasks/t0135_open_api_http_hardening_and_audit/evidence/README.md",
  "docs/tasks/t0135_open_api_http_hardening_and_audit/evidence/deleted_endpoint_check.json",
  "docs/tasks/t0135_open_api_http_hardening_and_audit/evidence/health.json",
  "docs/tasks/t0135_open_api_http_hardening_and_audit/evidence/observation.json",
  "docs/tasks/t0135_open_api_http_hardening_and_audit/evidence/runtime_log_detail.json",
  "docs/tasks/t0135_open_api_http_hardening_and_audit/evidence/runtime_logs_list.json",
  "docs/tasks/t0135_open_api_http_hardening_and_audit/evidence/task.json",
  "docs/tasks/t0135_open_api_http_hardening_and_audit/handoff.json",
  "docs/tasks/t0135_open_api_http_hardening_and_audit/progress.md",
  "docs/tasks/t0135_open_api_http_hardening_and_audit/review_code.md",
  "docs/tasks/t0135_open_api_http_hardening_and_audit/review_test.md",
  "docs/tasks/t0135_open_api_http_hardening_and_audit/task.md",
  "docs/tasks/t0136_risk_handoff_classification_edges/handoff.json",
  "docs/tasks/t0136_risk_handoff_classification_edges/progress.md",
  "docs/tasks/t0136_risk_handoff_classification_edges/review_code.md",
  "docs/tasks/t0136_risk_handoff_classification_edges/review_test.md",
  "docs/tasks/t0136_risk_handoff_classification_edges/task.md",
  "docs/tasks/t0137_firmware_removal_dead_code_and_test_gaps/handoff.json",
  "docs/tasks/t0137_firmware_removal_dead_code_and_test_gaps/progress.md",
  "docs/tasks/t0137_firmware_removal_dead_code_and_test_gaps/task.md",
  "docs/tasks/t0138_dual_peripheral_route_copy_and_protocol_cleanup/handoff.json",
  "docs/tasks/t0138_dual_peripheral_route_copy_and_protocol_cleanup/progress.md",
  "docs/tasks/t0138_dual_peripheral_route_copy_and_protocol_cleanup/review_code.md",
  "docs/tasks/t0138_dual_peripheral_route_copy_and_protocol_cleanup/review_test.md",
  "docs/tasks/t0138_dual_peripheral_route_copy_and_protocol_cleanup/task.md",
  "docs/tasks/t0139_bundled_ota_followup_polish/handoff.json",
  "docs/tasks/t0139_bundled_ota_followup_polish/progress.md",
  "docs/tasks/t0139_bundled_ota_followup_polish/review_code.md",
  "docs/tasks/t0139_bundled_ota_followup_polish/review_test.md",
  "docs/tasks/t0139_bundled_ota_followup_polish/task.md",
  "docs/tasks/t0140_risk_handoff_overblock_and_selfapp_color/handoff.json",
  "docs/tasks/t0140_risk_handoff_overblock_and_selfapp_color/progress.md",
  "docs/tasks/t0140_risk_handoff_overblock_and_selfapp_color/review_code.md",
  "docs/tasks/t0140_risk_handoff_overblock_and_selfapp_color/review_test.md",
  "docs/tasks/t0140_risk_handoff_overblock_and_selfapp_color/task.md",
  "docs/tasks/t0141_handoff_stale_branch_gate_failure/progress.md",
  "docs/tasks/t0141_handoff_stale_branch_gate_failure/task.md",
  "docs/tasks/t0142_host_dev_test_risk_blocked_coverage/handoff.json",
  "docs/tasks/t0142_host_dev_test_risk_blocked_coverage/progress.md",
  "docs/tasks/t0142_host_dev_test_risk_blocked_coverage/task.md",
  "docs/tasks/t0143_vlm_coordinate_clamp_page_cycle/progress.md",
  "docs/tasks/t0143_vlm_coordinate_clamp_page_cycle/task.md"
]
```
