# bundle_global_strategy

## Summary

战略适配总体成立但投入定级被分发形态缺口与非运行时 backlog 稀释：核心架构（无无障碍手势、ESP32 纯指针 HID、手机端离线 ASR/TTS、Mac 仅调试回归、加密快照）与随身离线助手目标一致，未见范围外产品扩张；但板载麦声学唤醒这一核心承诺尚无真机验收（仅按键/控制触发转写有 1 句真机成功记录且无尝试分母，t0127 声学唤醒 AC-0004 经豁免未执行），声学触发率与距离补验属核心承诺阻塞项，优先级高于一般语音 Medium 与文档口径问题；任何形态下必须先修的主题是护栏完整性（f_agent_decision_loop_01 坐标 Tap/语义 Swipe 绕过风险硬门禁、f_agent_host_vlm_02 无障碍为空时原子动作 fail-open、f_api_01 远程自解除 DEV_TEST 围栏）和急停可达性（f_api_03/f_api_05 慢速滴灌与限流饿死急停、f_agent_decision_loop_08、f_service_11），其次诚实回执假成功簇（f_bridge_02/f_bridge_04/f_bridge_05、f_agent_decision_loop_03）与 Mac 侧破坏性路径（f_hoste2e_01 刷写无回读、f_hoste2e_02 备份非原子覆盖唯一好备份）——后者虽非交付运行时，但会摧毁个人单板/唯一备份且修复便宜，应早于一般 Medium。个人单机侧载、受控 LAN、APK 与内置固件不外传、开放 API 默认关、设计信任为受控网络内完整 Token 持有者且实际拓扑与该假设一致（实际持有者与持有时长仍待用户明示）这一条件成立时，可接受残余风险包括已决策的明文 0.0.0.0 监听（f_api_02，决策文档明确拒绝 TLS 与接口收窄）、烘焙 HID_TOKEN 与空口令构建门禁（f_hoste2e_09、f_firmware_01，前提 Wi-Fi debug 默认关且镜像不外传）、180 秒配对窗首绑为 owner（f_firmware_02，前提近场物理可控）、testapp/debug 广播面（f_testapp_01、f_appbuild_06，前提 debug 变体不分发）、release 无签名/无 minify（f_appbuild_05，前提不对外发布），以及 f_ui_settings_01 解绑无确认在单人自用下 High 定级偏高（仍建议便宜修复）。现行操作证据偏个人 debug 侧载、量产售卖仅 parked 于 t0121，但当前预构建 APK 与内置 firmware.bin 的接收者仍未裁决，故 f_global_strategy_01 维持 Medium 且不降级；一旦分发形态变为对外共享 APK/固件或多用户部署，上述残余风险全部升级为发布阻塞。210 条中运行时产品 112 条、Mac 调试与测试靶场 39 条、开发机模板工具链 35 条、文档与历史 task 24 条；按总量等权处置会把 98 条非交付运行时问题与 59 条模板/历史文档问题置于护栏簇之前，定级应改按主题批次（护栏与围栏→急停→诚实回执→密钥出网与备份域→刷写备份完整性→上游模板通道→历史文档冻结）而非纯 severity 排序；.repo_template 修复通道在模板仓、本仓硬同步会覆盖，历史 task 552 文件以冻结不回写为准。

## Findings

- [Medium][85] docs/blueprint/decisions/20261209_open_api_listen_surface.md:9 — 分发形态与威胁模型未统一裁决，关键 findings 的严重度与修复投入无法定级

    - ID: f_global_strategy_01; verification: static
    - Evidence: 决策文档:9,15,23 以持有人自备受控网络的个人单设备为前提，明示保持 0.0.0.0 绑定、不做 TLS、不做子网白名单，残余风险靠受控网络与 Token 轮换; README.md:31 将开放 API 描述为供局域网/VPN 内其他 Agent 驱动手机，调用方范围宽于所有者本机回环自动化，未声明 Token 持有者信任级别; src/app/build.gradle.kts:26-33 release 无签名配置且 isMinifyEnabled=false，与对外发布形态不兼容，与个人侧载形态兼容，仓内无文档裁决二者; scripts/sync_firmware_asset.py:148（bundle f_hoste2e_09）要求共享 HID_TOKEN 明文烘焙进随 APK 分发的固件镜像，其影响完全取决于 APK 是否外传; git remote 为 GitHub https 且仓含 LICENSE，但远端可见性在仓内无记录，公开仓与私有仓下 f_docscurrent_05、f_docstasks_l_01 等隐私类定级不同
    - Impact: 同一批代码在个人侧载下是已接受残余风险（f_api_02、f_hoste2e_09、f_firmware_01、f_appbuild_05），在对外分发下是发布阻塞（明文窃听 Bearer、提取共享令牌、未签名产物、公开仓历史标识）；没有分发裁决，210 条的处置优先级无法成立，投入可能错配到 TLS、逐设备令牌或签名管线等不必要工程，或反之漏掉发布门禁。
    - Fix: 补一条分发决策记录并使各条件性 finding 引用同一前提：明确 (a) 仅所有者单机侧载且 APK/固件镜像/Token 不外传，或 (b) 允许向他人分享 APK 与内置固件。选 (a) 则将上述条件性项降级为已接受残余并写明触发升级的条件（外传、API 在不可信网络开启、多人共用 Token）；选 (b) 则将签名发布、逐设备 HID_TOKEN 注入、监听面收窄或 TLS 列为发布前阻塞。裁决前默认取决策文档的个人单设备假设，并将对外发布设为未决阻塞。

- [Medium][90] docs/reviews/review_20261209_231201/\_meta/repository_summary.md:74 — backlog 领域混杂：近半 findings 非交付运行时，模板与历史文档修复通道和冻结规则未区分

    - ID: f_global_strategy_02; verification: static
    - Evidence: 按 finding_index.json 前缀归类：运行时产品 112 条，Mac 调试/测试 39 条，.repo_template 工具链 35 条（f_taskops、f_templatesync、f_templatemisc、f_tasklifecycle），文档与历史 task 24 条（f_docs\*），合计 210; review_plan.json 文件构成：docs/tasks 552 文件、.repo_template 136 文件，而交付固件 src/firmware 仅 20 文件、src/app/src 198 文件，审阅面大头在非运行时与历史档案; AGENTS.md 读写规则表：.repo_template 写权归属为仅模板演进时修改，模板同步整树覆盖本仓副本，本仓直改的修复会被下次 sync 覆盖，修复通道在模板仓; 模板同步单元事实：apply 在单 FileTransaction 内硬同步 .repo_template 整树，消费仓不是该工具链的修复落点（bundle_local_template_sync_migrations）; 5 条 High 中 2 条非运行时（f_taskops_01 开发机 GIT\_\*、f_hoste2e_01 Mac 刷写无回读）、1 条为单人误触面（f_ui_settings_01），纯 severity 排序会把它们置于急停饿死等 Medium 安全簇之前
    - Impact: 等权处置 210 条会使近半投入流向本仓无法落地（模板）或不应回写（历史 task 已以当时代码为准、冻结不改史）的条目，并稀释运行时护栏与急停簇；个人开发者单人维护下机会成本直接表现为核心安全路径迟迟不修。
    - Fix: 按通道拆 backlog：运行时簇在本仓按主题批次修；Mac 脚本簇只修破坏性两项（f_hoste2e_01/f_hoste2e_02）其余排后；.repo_template 35 条走模板仓 issue 或随模板演进，不在本仓直改；历史 task 与文档死链类（f_docstasks_e\_\*、f_docscurrent_02 等）冻结，只在现行文档引用处加迁移注记，不做批量回写。

## questions

```json
[
  {
    "id": "q_strategy_01",
    "question": "产品分发形态到底是仅所有者单机侧载，还是允许把 APK 与内置固件镜像交给他人使用？",
    "units": [
      "app_build_manifest_debug",
      "host_scripts_e2e",
      "firmware_hid_bridge",
      "api_openapi"
    ],
    "evidence_needed": "release 决策记录或用户明示：APK 与 firmware.bin 的实际接收者、签名密钥保管方式、内置固件是否会离开所有者设备；仓内可观察的发布脚本、渠道配置或分发说明",
    "counterevidence": "若有书面裁决确立仅所有者侧载且 APK/镜像从不外传，则 f_hoste2e_09、f_firmware_01、f_appbuild_05、f_firmware_03 降为已接受残余，f_global_strategy_01 撤销为已决问题；反之出现任何对外分发渠道证据则全部升级为发布阻塞"
  },
  {
    "id": "q_strategy_02",
    "question": "GitHub 远端 omni_bot 当前可见性是公开还是私有，仓库历史是否应按公开仓标准脱敏？",
    "units": [
      "docs_current_root",
      "docs_tasks_late",
      "docs_tasks_early"
    ],
    "evidence_needed": "带时间戳的远端可见性证据（GitHub 仓库设置页或 API 响应中 private 字段），及是否计划引入外部贡献者",
    "counterevidence": "若远端为私有且无引入外部贡献者计划，f_docscurrent_05、f_docstasks_l_01 的隐私定级应下调一级，但历史清洗的成本收益仍需权衡；若为公开则维持现定级并应进入处置清单"
  },
  {
    "id": "q_strategy_03",
    "question": "INMP441 双口径分歧的真实边界是什么：板载麦声学唤醒触发已在真机验收，还是仅按键/控制触发后的录音转写已验收？",
    "units": [
      "voice_asr_tts",
      "docs_current_root",
      "docs_tasks_late",
      "firmware_hid_bridge"
    ],
    "evidence_needed": "带日期的真机验收记录，须区分 WakeNet 声学触发成功率/距离与按键触发录音转写两条路径，并给出所用麦克风型号与测试条件；t0095 原任务因 dropped 转办的闭环记录",
    "counterevidence": "若记录证明声学唤醒在目标麦克风与距离下已达可接受触发率，则 README 待补验表述作废、相关语音 finding 按已验收路径降级；若仅有按键转写证据，则声学唤醒仍为未验收的核心承诺缺口，相关投入优先级上升"
  },
  {
    "id": "q_strategy_04",
    "question": "开放 API 的 Token 实际持有者信任级别是什么：仅所有者本机经 adb forward 的自动化，还是可由半可信 Agent 实例长期持有并在不可信 LAN 上启用？",
    "units": [
      "api_openapi",
      "host_scripts_e2e",
      "agent_host_vlm_storage"
    ],
    "evidence_needed": "部署拓扑证据：Token 存放位置与持有进程、API 启用的网络类型（回环转发/家庭 LAN/VPN/蜂窝热点）、是否无人值守长时间开启；run_regression 与 guards 文档中对调用方的描述",
    "counterevidence": "若 Token 证明仅存在于所有者 Mac 且经回环转发、API 从不在不可信网络开启，则 f_api_02/f_api_03 可作已接受残余，但 f_api_01 围栏自解除仍因自动化本身是被围栏对象而维持必修；若半可信实例长期持 Token，则 f_api_01、f_api_02、f_api_06 全部上调并要求本机确认或 TLS"
  }
]
```

## question_decisions

```json
{
  "q_strategy_01": {
    "result": "needs_user",
    "reason": "采用精查全部证据：现行可操作路径确实偏个人侧载（无 release 签名/渠道、debug.keystore 后 adb install -r、test_cmd 只 assembleDebug、t0121 量产售卖设想 parked 且自述处于售卖前阶段），但 MIT 许可、packageRelease 门禁预留与自构建配对方并存，仓内仍无当前预构建 APK/firmware.bin 接收者与签名密钥、逐设备令牌供给的裁决，故维持 needs_user 而非确认个人侧载。战略判断维持：f_global_strategy_01 维持 Medium 不降级、不关闭，仅概率向个人侧载倾斜；对外发布仍按未决阻塞，个人条件成立时条件性 findings 作已接受残余的口径不变。",
    "followup_sha256": "487ceca2c224fa08bde6d17cdbb3617e9a567e7cf0ffe2d4e2bf7d3ad4353f67"
  },
  "q_strategy_02": {
    "result": "needs_user",
    "reason": "采用精查证据：MIT LICENSE 与无凭据 GitHub HTTPS remote 对公开/私有仓均成立，仓内无可见性自述、clone 指引或外部贡献者设施，本地无 private/visibility 字段，且审查自身按公开仓评估属假设不可循环引用。维持 needs_user，f_docscurrent_05、f_docstasks_l_01 不降级、继续按公开仓标准脱敏的谨慎口径；宏观判断不变，仅待用户提供带时间戳的 GitHub API/settings 可见性证据后才可下调隐私类定级。",
    "followup_sha256": "26d417e15298fd92cef0c63d48f7d87b60a9d7e40a7e8c5c9d9689118680b4fd"
  },
  "q_strategy_03": {
    "result": "confirmed",
    "reason": "采用精查 confirmed 结论及其证据链：唯一接麦后真机人声成功是 t0119 手动收音（代码语义为点击/控制字节 l 免唤醒收听）说打开设置 1 句成功、无尝试分母；同日 t0127 板载唤醒词 AC-0004 经用户豁免未实物执行，t0095/t0096/t0098 声学挂账无销账，wake_list/wake_set 与 t0118 截图均非声学 detect 证据。本回判改变宏观判断并已修订 summary：板载麦声学唤醒由原双口径不确定项改为核心承诺未验收阻塞项，触发率/距离补验优先级高于一般语音 Medium 与文档口径问题；仅按键链已验的事实同时降低按键转写路径的不确定性。",
    "followup_sha256": "3de5ca0cdb79d57ab4b76d7057cececcc6d835a97a5dc0d6a478e0be01a90af6"
  },
  "q_strategy_04": {
    "result": "needs_user",
    "reason": "部分采用并细化精查结论：设计信任级别可确认——否定仅回环，README/指南/skill/规格/架构均定位 LAN/VPN/自备穿透内其他 Agent，Token 是所有者显式开启后交给受控网络的完整持有者凭据而非半可信身份，决策文档据此拒绝 TLS 与绑定收窄；但实际持有者、持有时长与无人值守开启拓扑仓内无记录且服务端无有效期/时长门禁，仍须用户明示，故 result 维持 needs_user。战略影响：f_api_02/f_api_03 的可接受残余条件收紧为实际拓扑符合受控网络假设时成立，已写入 summary；f_api_01 维持必修，因为 DEV_TEST 围栏的被围栏对象正是持 Token 的自动化调用方，完整持有者身份不消除围栏自解除问题，与 q_strategy_01 的分发定级相互独立。",
    "followup_sha256": "4a20d04f59853f53c46f19d1697a18e60988467dc15d47ffbbb5a6b4415a92bf"
  }
}
```
