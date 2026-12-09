# 审阅结果决策

## 目录

docs/reviews/review_20261209_231201

## 报告来源

- 已读：bundle_cross_validation.md、bundle_followup_q_architecture_01.md、bundle_followup_q_architecture_02.md、bundle_followup_q_architecture_03.md、bundle_followup_q_architecture_04.md、bundle_followup_q_evolution_01.md、bundle_followup_q_evolution_02.md、bundle_followup_q_evolution_03.md、bundle_followup_q_evolution_04.md、bundle_followup_q_strategy_01.md、bundle_followup_q_strategy_02.md、bundle_followup_q_strategy_03.md、bundle_followup_q_strategy_04.md、bundle_followup_q_system_properties_01.md、bundle_followup_q_system_properties_02.md、bundle_followup_q_system_properties_03.md、bundle_followup_q_system_properties_04.md、bundle_global_architecture.md、bundle_global_evolution.md、bundle_global_strategy.md、bundle_global_system_properties.md、bundle_local_agent_decision_loop.md、bundle_local_agent_host_vlm_storage.md、bundle_local_api_openapi.md、bundle_local_app_build_manifest_debug.md、bundle_local_bridge_executor_input.md、bundle_local_docs_current_root.md、bundle_local_docs_tasks_early.md、bundle_local_docs_tasks_late.md、bundle_local_firmware_hid_bridge.md、bundle_local_host_scripts_e2e.md、bundle_local_host_unit_tests_probes.md、bundle_local_repo_task_lifecycle.md、bundle_local_repo_task_ops_view.md、bundle_local_service_capture_observer.md、bundle_local_template_sync_migrations.md、bundle_local_template_tests_docs_skills_misc.md、bundle_local_testapp_android.md、bundle_local_ui_main_chat.md、bundle_local_ui_settings_readiness.md、bundle_local_voice_asr_tts.md、bundle_repository_summary.md、review_intensive.md

- 缺失：无

- 合并说明：原始 226 条 finding（local 210 + global 8 + followup 8）→ 49 项决策（D9 + A35 + R5，同位置合并：f_agent_host_vlm_11 与 f_followup_sys01_01 同在 local_agent_runtime.kt:65 合并入 A12）。逐条映射：

    - bundle_followup_q_architecture_01.md:L9 f_followup_arch01_01 → A1
    - bundle_followup_q_architecture_02.md:L9 f_followup_arch02_01 → D9
    - bundle_followup_q_architecture_02.md:L15 f_followup_arch02_02 → D9
    - bundle_followup_q_architecture_02.md:L21 f_followup_arch02_03 → D9
    - bundle_followup_q_architecture_03.md:L9 f_followup_arch03_01 → D5
    - bundle_followup_q_architecture_03.md:L15 f_followup_arch03_02 → D5
    - bundle_followup_q_architecture_03.md:L21 f_followup_arch03_03 → D5
    - bundle_followup_q_system_properties_01.md:L9 f_followup_sys01_01 → A12
    - bundle_global_evolution.md:L9 f_global_evolution_01 → A30
    - bundle_global_evolution.md:L15 f_global_evolution_02 → D7
    - bundle_global_evolution.md:L21 f_global_evolution_03 → A29
    - bundle_global_strategy.md:L9 f_global_strategy_01 → D1
    - bundle_global_strategy.md:L15 f_global_strategy_02 → R5
    - bundle_global_system_properties.md:L9 f_global_system_01 → A1
    - bundle_global_system_properties.md:L15 f_global_system_02 → A5
    - bundle_global_system_properties.md:L21 f_global_system_03 → A9
    - bundle_local_agent_decision_loop.md:L73 f_agent_decision_loop_01 → A2
    - bundle_local_agent_decision_loop.md:L79 f_agent_decision_loop_02 → A2
    - bundle_local_agent_decision_loop.md:L85 f_agent_decision_loop_03 → A6
    - bundle_local_agent_decision_loop.md:L91 f_agent_decision_loop_04 → A33
    - bundle_local_agent_decision_loop.md:L97 f_agent_decision_loop_05 → A31
    - bundle_local_agent_decision_loop.md:L103 f_agent_decision_loop_06 → A33
    - bundle_local_agent_decision_loop.md:L109 f_agent_decision_loop_07 → A6
    - bundle_local_agent_decision_loop.md:L115 f_agent_decision_loop_08 → A5
    - bundle_local_agent_decision_loop.md:L121 f_agent_decision_loop_09 → A23
    - bundle_local_agent_decision_loop.md:L127 f_agent_decision_loop_10 → A35
    - bundle_local_agent_host_vlm_storage.md:L78 f_agent_host_vlm_01 → D5
    - bundle_local_agent_host_vlm_storage.md:L84 f_agent_host_vlm_02 → A1
    - bundle_local_agent_host_vlm_storage.md:L90 f_agent_host_vlm_03 → A12
    - bundle_local_agent_host_vlm_storage.md:L96 f_agent_host_vlm_04 → A13
    - bundle_local_agent_host_vlm_storage.md:L102 f_agent_host_vlm_05 → A31
    - bundle_local_agent_host_vlm_storage.md:L108 f_agent_host_vlm_06 → D3
    - bundle_local_agent_host_vlm_storage.md:L114 f_agent_host_vlm_07 → A13
    - bundle_local_agent_host_vlm_storage.md:L120 f_agent_host_vlm_08 → A13
    - bundle_local_agent_host_vlm_storage.md:L126 f_agent_host_vlm_09 → A12
    - bundle_local_agent_host_vlm_storage.md:L132 f_agent_host_vlm_10 → A10
    - bundle_local_agent_host_vlm_storage.md:L138 f_agent_host_vlm_11 → A12
    - bundle_local_agent_host_vlm_storage.md:L144 f_agent_host_vlm_12 → A33
    - bundle_local_agent_host_vlm_storage.md:L150 f_agent_host_vlm_13 → A14
    - bundle_local_agent_host_vlm_storage.md:L156 f_agent_host_vlm_14 → A32
    - bundle_local_agent_host_vlm_storage.md:L162 f_agent_host_vlm_15 → A24
    - bundle_local_agent_host_vlm_storage.md:L168 f_agent_host_vlm_16 → A28
    - bundle_local_api_openapi.md:L74 f_api_01 → D4
    - bundle_local_api_openapi.md:L80 f_api_02 → D3
    - bundle_local_api_openapi.md:L86 f_api_03 → A5
    - bundle_local_api_openapi.md:L92 f_api_04 → A15
    - bundle_local_api_openapi.md:L98 f_api_05 → A5
    - bundle_local_api_openapi.md:L104 f_api_06 → A15
    - bundle_local_api_openapi.md:L110 f_api_07 → A14
    - bundle_local_api_openapi.md:L116 f_api_08 → A15
    - bundle_local_api_openapi.md:L122 f_api_09 → A15
    - bundle_local_api_openapi.md:L128 f_api_10 → A15
    - bundle_local_api_openapi.md:L134 f_api_11 → A15
    - bundle_local_api_openapi.md:L140 f_api_12 → A13
    - bundle_local_api_openapi.md:L146 f_api_13 → A15
    - bundle_local_app_build_manifest_debug.md:L74 f_appbuild_01 → D9
    - bundle_local_app_build_manifest_debug.md:L80 f_appbuild_02 → D9
    - bundle_local_app_build_manifest_debug.md:L86 f_appbuild_03 → D3
    - bundle_local_app_build_manifest_debug.md:L92 f_appbuild_04 → D5
    - bundle_local_app_build_manifest_debug.md:L98 f_appbuild_05 → D1
    - bundle_local_app_build_manifest_debug.md:L104 f_appbuild_06 → A17
    - bundle_local_app_build_manifest_debug.md:L110 f_appbuild_07 → D9
    - bundle_local_app_build_manifest_debug.md:L116 f_appbuild_08 → A29
    - bundle_local_app_build_manifest_debug.md:L122 f_appbuild_09 → R2
    - bundle_local_bridge_executor_input.md:L67 f_bridge_01 → A8
    - bundle_local_bridge_executor_input.md:L73 f_bridge_02 → A6
    - bundle_local_bridge_executor_input.md:L79 f_bridge_03 → A7
    - bundle_local_bridge_executor_input.md:L85 f_bridge_04 → A6
    - bundle_local_bridge_executor_input.md:L91 f_bridge_05 → A6
    - bundle_local_bridge_executor_input.md:L97 f_bridge_06 → A8
    - bundle_local_bridge_executor_input.md:L103 f_bridge_07 → A23
    - bundle_local_docs_current_root.md:L59 f_docscurrent_01 → A28
    - bundle_local_docs_current_root.md:L65 f_docscurrent_02 → R1
    - bundle_local_docs_current_root.md:L71 f_docscurrent_03 → A28
    - bundle_local_docs_current_root.md:L77 f_docscurrent_04 → A28
    - bundle_local_docs_current_root.md:L83 f_docscurrent_05 → D2
    - bundle_local_docs_current_root.md:L89 f_docscurrent_06 → A28
    - bundle_local_docs_current_root.md:L95 f_docscurrent_07 → R3
    - bundle_local_docs_current_root.md:L101 f_docscurrent_08 → A28
    - bundle_local_docs_current_root.md:L107 f_docscurrent_09 → A28
    - bundle_local_docs_tasks_early.md:L57 f_docstasks_e_01 → A27
    - bundle_local_docs_tasks_early.md:L63 f_docstasks_e_02 → A28
    - bundle_local_docs_tasks_early.md:L69 f_docstasks_e_03 → R1
    - bundle_local_docs_tasks_early.md:L75 f_docstasks_e_04 → D2
    - bundle_local_docs_tasks_early.md:L81 f_docstasks_e_05 → R1
    - bundle_local_docs_tasks_early.md:L87 f_docstasks_e_06 → R1
    - bundle_local_docs_tasks_early.md:L93 f_docstasks_e_07 → R1
    - bundle_local_docs_tasks_late.md:L58 f_docstasks_l_01 → D2
    - bundle_local_docs_tasks_late.md:L64 f_docstasks_l_02 → A28
    - bundle_local_docs_tasks_late.md:L70 f_docstasks_l_03 → R1
    - bundle_local_docs_tasks_late.md:L76 f_docstasks_l_04 → R1
    - bundle_local_docs_tasks_late.md:L82 f_docstasks_l_05 → R1
    - bundle_local_docs_tasks_late.md:L88 f_docstasks_l_06 → R1
    - bundle_local_docs_tasks_late.md:L94 f_docstasks_l_07 → R1
    - bundle_local_docs_tasks_late.md:L100 f_docstasks_l_08 → D6
    - bundle_local_firmware_hid_bridge.md:L71 f_firmware_01 → D7
    - bundle_local_firmware_hid_bridge.md:L77 f_firmware_02 → A22
    - bundle_local_firmware_hid_bridge.md:L83 f_firmware_03 → D7
    - bundle_local_firmware_hid_bridge.md:L89 f_firmware_04 → A22
    - bundle_local_firmware_hid_bridge.md:L95 f_firmware_05 → A22
    - bundle_local_firmware_hid_bridge.md:L101 f_firmware_06 → A22
    - bundle_local_firmware_hid_bridge.md:L107 f_firmware_07 → A29
    - bundle_local_host_scripts_e2e.md:L79 f_hoste2e_01 → A4
    - bundle_local_host_scripts_e2e.md:L85 f_hoste2e_02 → A4
    - bundle_local_host_scripts_e2e.md:L91 f_hoste2e_03 → A4
    - bundle_local_host_scripts_e2e.md:L97 f_hoste2e_04 → A19
    - bundle_local_host_scripts_e2e.md:L103 f_hoste2e_05 → A19
    - bundle_local_host_scripts_e2e.md:L109 f_hoste2e_06 → A18
    - bundle_local_host_scripts_e2e.md:L115 f_hoste2e_07 → A18
    - bundle_local_host_scripts_e2e.md:L121 f_hoste2e_08 → D3
    - bundle_local_host_scripts_e2e.md:L127 f_hoste2e_09 → D7
    - bundle_local_host_scripts_e2e.md:L133 f_hoste2e_10 → A14
    - bundle_local_host_scripts_e2e.md:L139 f_hoste2e_11 → A18
    - bundle_local_host_scripts_e2e.md:L145 f_hoste2e_12 → A19
    - bundle_local_host_scripts_e2e.md:L151 f_hoste2e_13 → A19
    - bundle_local_host_scripts_e2e.md:L157 f_hoste2e_14 → A19
    - bundle_local_host_scripts_e2e.md:L163 f_hoste2e_15 → A19
    - bundle_local_host_scripts_e2e.md:L169 f_hoste2e_16 → A19
    - bundle_local_host_scripts_e2e.md:L175 f_hoste2e_17 → A8
    - bundle_local_host_scripts_e2e.md:L181 f_hoste2e_18 → A8
    - bundle_local_host_scripts_e2e.md:L187 f_hoste2e_19 → A18
    - bundle_local_host_scripts_e2e.md:L193 f_hoste2e_20 → A19
    - bundle_local_host_scripts_e2e.md:L199 f_hoste2e_21 → A4
    - bundle_local_host_scripts_e2e.md:L205 f_hoste2e_22 → A4
    - bundle_local_host_scripts_e2e.md:L211 f_hoste2e_23 → A19
    - bundle_local_host_unit_tests_probes.md:L63 f_hostunit_01 → A23
    - bundle_local_host_unit_tests_probes.md:L69 f_hostunit_02 → A23
    - bundle_local_host_unit_tests_probes.md:L75 f_hostunit_03 → A23
    - bundle_local_host_unit_tests_probes.md:L81 f_hostunit_04 → A23
    - bundle_local_host_unit_tests_probes.md:L87 f_hostunit_05 → A23
    - bundle_local_host_unit_tests_probes.md:L93 f_hostunit_06 → A24
    - bundle_local_host_unit_tests_probes.md:L99 f_hostunit_07 → A35
    - bundle_local_host_unit_tests_probes.md:L105 f_hostunit_08 → A23
    - bundle_local_host_unit_tests_probes.md:L111 f_hostunit_09 → A28
    - bundle_local_repo_task_lifecycle.md:L61 f_tasklifecycle_01 → A25
    - bundle_local_repo_task_lifecycle.md:L67 f_tasklifecycle_02 → A25
    - bundle_local_repo_task_lifecycle.md:L73 f_tasklifecycle_03 → A25
    - bundle_local_repo_task_lifecycle.md:L79 f_tasklifecycle_04 → A25
    - bundle_local_repo_task_lifecycle.md:L85 f_tasklifecycle_05 → A25
    - bundle_local_repo_task_lifecycle.md:L91 f_tasklifecycle_06 → A25
    - bundle_local_repo_task_lifecycle.md:L97 f_tasklifecycle_07 → A25
    - bundle_local_repo_task_lifecycle.md:L103 f_tasklifecycle_08 → A25
    - bundle_local_repo_task_ops_view.md:L74 f_taskops_01 → D8
    - bundle_local_repo_task_ops_view.md:L80 f_taskops_02 → A26
    - bundle_local_repo_task_ops_view.md:L86 f_taskops_03 → A26
    - bundle_local_repo_task_ops_view.md:L92 f_taskops_04 → R4
    - bundle_local_repo_task_ops_view.md:L98 f_taskops_05 → A26
    - bundle_local_repo_task_ops_view.md:L104 f_taskops_06 → A26
    - bundle_local_repo_task_ops_view.md:L110 f_taskops_07 → A26
    - bundle_local_repo_task_ops_view.md:L116 f_taskops_08 → A26
    - bundle_local_repo_task_ops_view.md:L122 f_taskops_09 → A32
    - bundle_local_service_capture_observer.md:L73 f_service_01 → A20
    - bundle_local_service_capture_observer.md:L79 f_service_02 → A20
    - bundle_local_service_capture_observer.md:L85 f_service_03 → A20
    - bundle_local_service_capture_observer.md:L91 f_service_04 → A20
    - bundle_local_service_capture_observer.md:L97 f_service_05 → D5
    - bundle_local_service_capture_observer.md:L103 f_service_06 → A21
    - bundle_local_service_capture_observer.md:L109 f_service_07 → A21
    - bundle_local_service_capture_observer.md:L115 f_service_08 → A21
    - bundle_local_service_capture_observer.md:L121 f_service_09 → A21
    - bundle_local_service_capture_observer.md:L127 f_service_10 → A21
    - bundle_local_service_capture_observer.md:L133 f_service_11 → A5
    - bundle_local_service_capture_observer.md:L139 f_service_12 → A31
    - bundle_local_service_capture_observer.md:L145 f_service_13 → A20
    - bundle_local_service_capture_observer.md:L151 f_service_14 → D9
    - bundle_local_template_sync_migrations.md:L67 f_templatesync_01 → A27
    - bundle_local_template_sync_migrations.md:L73 f_templatesync_02 → A27
    - bundle_local_template_sync_migrations.md:L79 f_templatesync_03 → A27
    - bundle_local_template_sync_migrations.md:L85 f_templatesync_04 → A27
    - bundle_local_template_sync_migrations.md:L91 f_templatesync_05 → A27
    - bundle_local_template_sync_migrations.md:L97 f_templatesync_06 → A27
    - bundle_local_template_sync_migrations.md:L103 f_templatesync_07 → A27
    - bundle_local_template_sync_migrations.md:L109 f_templatesync_08 → A27
    - bundle_local_template_tests_docs_skills_misc.md:L70 f_templatemisc_01 → A27
    - bundle_local_template_tests_docs_skills_misc.md:L76 f_templatemisc_02 → A27
    - bundle_local_template_tests_docs_skills_misc.md:L82 f_templatemisc_03 → A27
    - bundle_local_template_tests_docs_skills_misc.md:L88 f_templatemisc_04 → A27
    - bundle_local_template_tests_docs_skills_misc.md:L94 f_templatemisc_05 → A27
    - bundle_local_template_tests_docs_skills_misc.md:L100 f_templatemisc_06 → A27
    - bundle_local_template_tests_docs_skills_misc.md:L106 f_templatemisc_07 → A28
    - bundle_local_template_tests_docs_skills_misc.md:L112 f_templatemisc_08 → A28
    - bundle_local_template_tests_docs_skills_misc.md:L118 f_templatemisc_09 → A27
    - bundle_local_template_tests_docs_skills_misc.md:L124 f_templatemisc_10 → A27
    - bundle_local_testapp_android.md:L67 f_testapp_01 → A17
    - bundle_local_testapp_android.md:L73 f_testapp_02 → A34
    - bundle_local_testapp_android.md:L79 f_testapp_03 → A34
    - bundle_local_testapp_android.md:L85 f_testapp_04 → A34
    - bundle_local_testapp_android.md:L91 f_testapp_05 → A34
    - bundle_local_testapp_android.md:L97 f_testapp_06 → A23
    - bundle_local_testapp_android.md:L103 f_testapp_07 → A24
    - bundle_local_ui_main_chat.md:L66 f_ui_main_01 → A11
    - bundle_local_ui_main_chat.md:L72 f_ui_main_02 → A11
    - bundle_local_ui_main_chat.md:L78 f_ui_main_03 → A11
    - bundle_local_ui_main_chat.md:L84 f_ui_main_04 → A11
    - bundle_local_ui_main_chat.md:L90 f_ui_main_05 → A10
    - bundle_local_ui_main_chat.md:L96 f_ui_main_06 → D9
    - bundle_local_ui_main_chat.md:L102 f_ui_main_07 → A7
    - bundle_local_ui_main_chat.md:L108 f_ui_main_08 → A33
    - bundle_local_ui_main_chat.md:L114 f_ui_main_09 → A24
    - bundle_local_ui_main_chat.md:L120 f_ui_main_10 → A24
    - bundle_local_ui_main_chat.md:L126 f_ui_main_11 → A33
    - bundle_local_ui_main_chat.md:L132 f_ui_main_12 → A33
    - bundle_local_ui_main_chat.md:L138 f_ui_main_13 → A35
    - bundle_local_ui_settings_readiness.md:L70 f_ui_settings_01 → A3
    - bundle_local_ui_settings_readiness.md:L76 f_ui_settings_02 → D5
    - bundle_local_ui_settings_readiness.md:L82 f_ui_settings_03 → A7
    - bundle_local_ui_settings_readiness.md:L88 f_ui_settings_04 → A9
    - bundle_local_ui_settings_readiness.md:L94 f_ui_settings_05 → A9
    - bundle_local_ui_settings_readiness.md:L100 f_ui_settings_06 → A9
    - bundle_local_ui_settings_readiness.md:L106 f_ui_settings_07 → A9
    - bundle_local_ui_settings_readiness.md:L112 f_ui_settings_08 → A10
    - bundle_local_ui_settings_readiness.md:L118 f_ui_settings_09 → A31
    - bundle_local_ui_settings_readiness.md:L124 f_ui_settings_10 → A9
    - bundle_local_ui_settings_readiness.md:L130 f_ui_settings_11 → A24
    - bundle_local_ui_settings_readiness.md:L136 f_ui_settings_12 → A21
    - bundle_local_ui_settings_readiness.md:L142 f_ui_settings_13 → A32
    - bundle_local_ui_settings_readiness.md:L148 f_ui_settings_14 → A9
    - bundle_local_voice_asr_tts.md:L77 f_voice_01 → A16
    - bundle_local_voice_asr_tts.md:L83 f_voice_02 → A16
    - bundle_local_voice_asr_tts.md:L89 f_voice_03 → A16
    - bundle_local_voice_asr_tts.md:L95 f_voice_04 → A16
    - bundle_local_voice_asr_tts.md:L101 f_voice_05 → A16
    - bundle_local_voice_asr_tts.md:L107 f_voice_06 → A16
    - bundle_local_voice_asr_tts.md:L113 f_voice_07 → A16
    - bundle_local_voice_asr_tts.md:L119 f_voice_08 → A16
    - bundle_local_voice_asr_tts.md:L125 f_voice_09 → A16

## 统计

- 采纳：35 项
- 不采纳：5 项
- 待决定：9 项

## 待决定项（请先决策）

### D1. 分发形态与威胁模型裁决（决定多项定级）

- 来源：bundle_global_strategy, bundle_local_app_build_manifest_debug
- 位置：docs/blueprint/decisions/20261209_open_api_listen_surface.md:9; src/app/build.gradle.kts:28
- 优先级：HIGH
- 详细判断理由：分发形态未裁决直接决定 release 签名/minify、Token 烘焙、OTA 签名等项的定级与是否发布阻塞（精查 q_strategy_01/q_evolution_01 均为 needs_user）。仓内证据偏个人侧载：debug keystore 侧载 install -r、单台魅族 20、量产售卖仅 parked 于 t0121、无渠道与签名配置；但 MIT 许可与 packageRelease 门禁并存，无书面决策。任何形态下本项须先裁决。
- 选项：
    - A 仅所有者单机侧载：落书面决策（签名密钥仅本机保管、APK 与内置 firmware.bin 不外传），f_appbuild_05 按侧载现状接受
    - B 对外分发：发布前完成签名配置、开启 minify、per-device Token 与 OTA 签名（与 D7 选项 B/C 联动）
    - C 暂不定：按对外分发标准先行加固，裁决后回溯
- 推荐：A
- 推荐理由：仓内全部操作证据指向个人单机使用，选 A 成本最低且与既有工作方式一致；但选 A 的前提是把“不外传”落为书面决策并指定签名密钥保管人，否则应选 C。
- 用户决策：

### D2. 仓库可见性与历史隐私处置

- 来源：bundle_local_docs_current_root, bundle_local_docs_tasks_late, bundle_local_docs_tasks_early
- 位置：docs/handoff.md:16; docs/tasks/t0092_ble_home_notify_overflow/task.md:17; docs/tasks/t0011_receiver_tls_accept/review_code.md:119
- 优先级：MEDIUM
- 详细判断理由：现行文档与历史存档含内网地址、家目录路径、完整设备标识与个人采购交易信息类型残留（报告仅记位置与类型）。精查 q_strategy_02 为 needs_user：LICENSE 与 remote 形态不能区分公开/私有，仓内无可见性自述。可见性决定历史清洗的必要性与成本。
- 选项：
    - A 按公开仓处置：现行文档立即脱敏，历史清洗范围单独评估（git 历史重写成本另行裁决），新增前向脱敏门禁
    - B 确认私有后仅前向脱敏，历史冻结不清洗
    - C 接受风险：仅现行文档脱敏，历史保持
- 推荐：A
- 推荐理由：可见性未证伪前按公开谨慎口径；现行文档脱敏成本低、无争议，先执行该部分，历史清洗与否在确认可见性后另行决定，避免无依据重写历史。
- 用户决策：

### D3. 开放 API 监听面、明文通道与 Token 实际拓扑

- 来源：bundle_local_api_openapi, bundle_local_host_scripts_e2e, bundle_local_app_build_manifest_debug, bundle_local_agent_host_vlm_storage
- 位置：src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:54; tests/e2e/run_regression.py:398; src/app/src/main/AndroidManifest.xml:38; src/app/src/main/java/com/aiou/agent/agent/vlm_profile.kt:57
- 优先级：MEDIUM
- 详细判断理由：API 明文 HTTP 绑 0.0.0.0 系已记录决策（受控 LAN/VPN 假设），但全局 cleartext 开启、VLM 端点允许 http 携带 Bearer 与截图、--api-url 允许任意明文远程地址。精查 q_strategy_04：设计信任为受控网络内完整持有者，实际拓扑（回环 forward 还是不可信 LAN 长开）仓内无记录，needs_user。拓扑决定本项是已接受残余还是必修。
- 选项：
    - A 仅本机回环使用：API 绑 127.0.0.1（ADB forward），--api-url 限回环或明文强警告，cleartext 按域收紧（networkSecurityConfig），VLM http 仅回环/私网且明文警告
    - B 受控 LAN/VPN 使用：维持 0.0.0.0 明文决策，前提是网络受控且 Token 不外发，文档明示使用条件
    - C 半可信长期持有：上 TLS、短期凭据或每会话本机确认
- 推荐：A
- 推荐理由：默认回归拓扑即回环 forward，收紧成本最低且不破坏既有自动化；若实际需要局域网其他 Agent，请选 B 并明示网络受控。
- 用户决策：

### D4. 远程可改 scope_mode 的能力分级（围栏自解除）

- 来源：bundle_local_api_openapi
- 位置：src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:438
- 优先级：HIGH
- 详细判断理由：持 Token 方可远程把 DEV_TEST 切成 DAILY，围栏对象即远程调用方本身。证伪 partial 吸收：技能文档明示远程可改、回归流程依赖远程切入方向、运行中 VLM 任务用启动快照不即时生效——故“未授权前提”与 mid-task 影响不成立，但后续任务与原子操作即刻生效（standalone_agent_host 每次重读配置）仍成立，定级保留 HIGH。修法须兼容回归依赖，属能力分级取舍。
- 选项：
    - A 完全移出远程可改字段，仅本机 UI 修改；回归改走本机通道切入 DEV_TEST 并回读
    - B 单向棘轮：远程仅可 DAILY→DEV_TEST 收紧方向，放宽 DEV_TEST→DAILY 须本机确认且 busy 时拒绝并写审计
    - C 维持明示可改仅文档对齐，接受自动化自解除风险
- 推荐：B
- 推荐理由：回归依赖的主要是切入 DEV_TEST 的收紧方向，棘轮保留该能力且改动面小于 A；A 最干净但需重做回归切换通道。
- 用户决策：

### D5. 敏感数据出口统一收口（截图/剪贴板相邻/Token 字段）

- 来源：bundle_followup_q_architecture_03, bundle_local_service_capture_observer, bundle_local_agent_host_vlm_storage, bundle_local_app_build_manifest_debug, bundle_local_ui_settings_readiness
- 位置：src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:288; src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt:90; src/app/src/main/AndroidManifest.xml:33; src/app/src/main/java/com/aiou/agent/service/capture_gate.kt:4; src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:460; src/app/src/main/res/xml/data_extraction_rules.xml:6; src/app/src/main/res/layout/include_settings_sheets.xml:1099
- 优先级：MEDIUM
- 详细判断理由：精查 confirmed：9 跳中 8 跳信号消费不一致、0 跳干净，passwordField 在图/盘/API/日志四目的地待遇不一。证伪 partial 吸收：多跳为文档明示设计（日志不打码）、guard-on 时 VLM 跳一致，部分计数为非密码信号跳，High 聚合定级高估，故降为 MEDIUM；核心缺口（无统一信号×目的地收口、与 riskGuard 开关耦合）成立。备份域生效范围精查 insufficient（f_followup_arch03_03），须真机换机转移核对后定案，不在本项内预设结论。剪贴板三写入点已另由 A7 立即修标记与清除，本项处理 capture/日志/API/备份四目的地。
- 选项：
    - A 目的地分级收口：capture 一次分类并以不可升级的类型化 Frame 传播至 VLM/日志/API/备份，日志加密或导出脱敏、API 字段级许可、备份排除 file 域中 runtime_logs、Token 字段掩码，与 riskGuard 开关解耦
    - B capture 层统一拒绝敏感帧：一律不截图/不发图
    - C 维持现状，仅补文档明示各目的地差异
- 推荐：A
- 推荐理由：B 在复杂页面误杀率高且破坏支付/密码页正常任务流；C 不解决四目的地四待遇的漂移。分级收口与已明示的日志留存取舍兼容。
- 用户决策：

### D6. INMP441 声学唤醒验收与产品承诺口径

- 来源：bundle_local_docs_tasks_late
- 位置：README.md:105
- 优先级：MEDIUM
- 详细判断理由：精查 q_strategy_03 confirmed：仅按键/控制触发转写有 1 句真机记录（t0119 打开设置，无分母与触发率），WakeNet 声学喊词无真机验收记录，t0127 声学 AC-0004 已豁免、deploy 未执行。README 仍称待补验并引用已 dropped 的 t0095，与后续到货/按键验证记录矛盾。声学唤醒是核心卖点，不能长期挂账。
- 选项：
    - A 补声学真机验收：目标麦克风与距离下记录触发率/误唤醒，同步 README/spec/testing 口径
    - B 产品降级为按键/胶囊唤醒：改 spec 与 README 承诺，移除声学唤醒验收目标
    - C 维持待补验表述挂账
- 推荐：A
- 推荐理由：硬件路径已通（按键转写已验），补验收的增量成本最低且能闭合核心承诺；若验收不达标再转 B 改口径。
- 用户决策：

### D7. HID_TOKEN 与 OTA 信任演进

- 来源：bundle_local_firmware_hid_bridge, bundle_global_evolution, bundle_local_host_scripts_e2e
- 位置：src/firmware/build.sh:25; src/firmware/hid_bridge/ota_session.h:252; src/firmware/hid_bridge/hid_bridge.ino:47; scripts/sync_firmware_asset.py:148
- 优先级：MEDIUM
- 详细判断理由：HID_TOKEN 编译期烘焙耦合设备镜像/APK 内置资产/手机加密配置三处（+构建源头 secrets.h），无运行时轮换；OTA 只验客户端自带 SHA-256，无镜像签名与版本单调；构建不拒绝空/占位口令。本项评级完全依赖 D1 分发形态：个人侧载不外传时为可接受残余，对外分发时全部升级为发布阻塞（精查 q_evolution_01 needs_user）。
- 选项：
    - A 个人侧载维持：共享编译口令 + SHA 完整性，前提 D1 选仅所有者侧载且镜像不外传、secrets.h 不入库
    - B 口令 epoch 双口令轮换窗口 + OTA 镜像签名与版本单调性
    - C 每设备唯一 Token provision + OTA 签名
- 推荐：A
- 推荐理由：在 D1=A（仅所有者侧载）前提下维持现状并补构建期空/占位口令硬门即可；若 D1 选对外分发，本项自动转 C 并按 HIGH 处置，须在 D1 裁决后联动确认。
- 用户决策：

### D8. 模板缺陷修复通道与临时处置边界

- 来源：bundle_local_repo_task_ops_view
- 位置：.repo_template/scripts/repo_task/git_ops.py:81
- 优先级：HIGH
- 详细判断理由：git 中央封装未用 controlled_git_env（证伪 agree，HIGH 恰当）。精查 q_evolution_02 confirmed：.repo_template 整树硬同步、AGENTS 明文仅模板演进时修改、本地改动会被下次同步覆盖，模板仓修复→本仓 apply 为唯一持久通道；时效子项 insufficient（无 SLA/回合台账），临时处置无正面明文。本项裁决决定 A25/A26/A27 全部模板项的落地方式。
- 选项：
    - A 上游模板仓修复后经 sync apply 合入本仓，并登记上报跟踪（template-issue-report）
    - B 本仓临时补丁并接受被同步覆盖的风险，同步时人工重放
    - C 冻结不修，仅登记风险
- 推荐：A
- 推荐理由：唯一持久通道已由条文与历史回执实证（t0029/t0090）；临时补丁会被覆盖且产生无主代码。时效未决应通过上报跟踪而非本地绕过解决。
- 用户决策：A（2026-12-09 用户明示：模板有缺陷直接走 issue report 通道；已发布 TuTouPower/repo_template#108（Git 环境）、#109（task 引擎与事务回滚）、#110（同步与清理安全），本地完整版+脱敏版存 .scratch/repo_template_issues/20261209-23411{3,4,5}）

### D9. 唤醒入口来源分级（深链/广播/USB）

- 来源：bundle_local_app_build_manifest_debug, bundle_local_service_capture_observer, bundle_local_ui_main_chat, bundle_followup_q_architecture_02
- 位置：src/app/src/main/AndroidManifest.xml:98; src/app/src/main/AndroidManifest.xml:54; src/app/src/main/res/xml/usb_device_filter.xml:3; src/app/src/main/java/com/aiou/agent/service/wake_intent.kt:19; src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:358; src/app/src/main/java/com/aiou/agent/service/wake_intent.kt:19; src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:358; src/app/src/main/AndroidManifest.xml:42
- 优先级：MEDIUM
- 详细判断理由：精查 q_architecture_02 confirmed：aiou://wake 的 VIEW 系 554147a matching-deep-link/ADB 兜底残留，t0035 起只认物理唤醒，全仓无远程唤醒产品背书；WakeTrigger 抹平来源后 VIEW 与 NFC 同权开麦，BootReceiver exported 无门、USB 仅 VID 过滤。物理存在证明在软件层不成立。修复方向明确但保留何种入口属产品取舍。
- 选项：
    - A WakeTrigger 拆 PHYSICAL_NFC/PHYSICAL_USB/VIEW 三态：VIEW 仅 autoStandby 不开手机麦，BootReceiver 加权限门，USB attach 与 deviceList 交叉核对
    - B 完全移除 VIEW 深链入口，仅保留 NFC/USB
    - C 维持等权三入口
- 推荐：A
- 推荐理由：B 可能误伤部分系统下 NFC 回落 VIEW 的碰卡路径（须真机核验 NTAG215 分发），A 保留碰卡体验同时关闭浏览器向量并压低 App 伪造残余。
- 用户决策：

## 采纳项

### A1. 护栏效应点 fail-closed 两层收口

- 来源：bundle_local_agent_host_vlm_storage, bundle_global_system_properties, bundle_followup_q_architecture_01
- 位置：src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:564; src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:595; src/app/src/debug/java/com/aiou/agent/bridge/BleHidDebugReceiver.kt:161
- 优先级：MEDIUM
- 详细判断理由：原子路径在无障碍服务为空时整段跳过护栏、风险关闭时锁屏底线在原子 API 路径同时放行；精查确认三链汇聚 PeripheralActuator.execute 单点可达，但须保留上层 GuardOutcome 语义，debug 直调为残余绕行。
- 修复说明：standalone_agent_host.kt:564 删 null 跳过分支；PeripheralActuator 构造注入 Host 自有 snapshotProvider/scopeModeProvider/riskGuardEnabled（禁调用方传布尔自证），无快照拒效应动作；锁屏检查与 riskGuardEnabled 解耦（约 :595）；豁免 Wait/Home/release/reset 安全动作；收窄 activePointer()/activeTextRouter() 暴露（约 :1390），debug 接收器改走 execute。

### A2. 动作链与语义动作修复

- 来源：bundle_local_agent_decision_loop
- 位置：src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:192; src/app/src/main/java/com/aiou/agent/agent/semantic_actions.kt:137
- 优先级：HIGH
- 详细判断理由：证伪 agree：坐标 Tap/语义 Swipe 的 textOf 为空，解析后落点目标标签从未进入 RiskGuard，仅剩模型自报 risk 单层；长滑小容器时 coerceIn 上下界倒置抛异常中断任务。
- 修复说明：agent_action_chain.kt:192-224 解析后以落点 label/viewId（非输入语境 suspiciousText）重跑 RiskGuard.notice，Swipe containerTarget 纳入风险文本；semantic_actions.kt:137 对 coerceIn 上下界倒置宽容钳制（min/max 规范化）并补小容器长滑用例。

### A3. 解除外设绑定二次确认

- 来源：bundle_local_ui_settings_readiness
- 位置：src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:546
- 优先级：MEDIUM
- 详细判断理由：证伪 partial 吸收：无确认属实，但触发限已连接误触、180 秒窗有限且可经重新配对恢复、抢绑需近场抢先，HIGH 高估降 MEDIUM；修复便宜且与同页其它危险操作一致。
- 修复说明：AgentSettingsActivity.kt:546 点击后先 AlertDialog 说明解绑与重开 180 秒配对窗后果，确认才调 unpairPeripheral()。

### A4. 固件刷写与备份完整性

- 来源：bundle_local_host_scripts_e2e
- 位置：scripts/firmware_flash.py:268; scripts/firmware_flash.py:163; scripts/firmware_flash.py:147; scripts/firmware_flash.py:263; scripts/pack_wake_models.py:148
- 优先级：MEDIUM
- 详细判断理由：证伪 partial 吸收：run_flash 无回读属实，但退出码已查、有校验备份前置与 rollback 路径、有人值守，HIGH 高估降 MEDIUM；备份直写可摧毁既有好备份是独立中危。
- 修复说明：scripts/firmware_flash.py:266 复用 rollback 的 verify-flash 做刷后回读（含 SHA/分区表）；backup 先写临时文件校验后 rename、manifest 原子写；runner 加 timeout；flash_size 参数贯通删除硬编码 16MB；pack_wake_models.py 双产物全部生成校验后再双 rename。

### A5. 急停端到端可达性

- 来源：bundle_local_api_openapi, bundle_local_agent_decision_loop, bundle_local_service_capture_observer, bundle_global_system_properties
- 位置：src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:318; src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:273; src/app/src/main/java/com/aiou/agent/agent/hard_stop.kt:89; src/app/src/main/java/com/aiou/agent/service/on_demand_capture.kt:91; src/app/src/main/java/com/aiou/agent/agent/hard_stop.kt:37
- 优先级：MEDIUM
- 详细判断理由：全局精查确认：急停在入站限流、慢速滴灌占满 worker、串行回调等待、在途截图不复检四段均可被延迟，无一层拥有端到端 deadline；四问精查未提供升格依据，维持 MEDIUM。
- 修复说明：open_api_http.kt stop 路由独立高优先队列豁免限流；请求加总时限；hard_stop.kt 回调单项隔离并并行/超时后强制释放 HID；AiOuAccessibilityService.captureOnDemandShot 成功后复检 stop；定义并测试端到端停机预算分配。

### A6. 诚实回执假成功修复

- 来源：bundle_local_bridge_executor_input, bundle_local_agent_decision_loop
- 位置：src/app/src/main/java/com/aiou/agent/input/ime_commit_and_readback.kt:106; src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:473; src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:214; src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:41; src/app/src/main/java/com/aiou/agent/agent/prompt_assembler.kt:83
- 优先级：MEDIUM
- 详细判断理由：精查 q_system_properties_04 确认污染链成立：IME 桥丢弃布尔结果恒报成功、密码掩码非空即判提交、空文本谎报 verified、同链 Finish 凭 priorChain 放行、禁用工具仅提示词裁剪。
- 修复说明：ime_commit_and_readback.kt:106 检查 InputConnection 返回值，失败不报 verified；text_input_router.kt:473 密码框以回读匹配为准、掩码不作提交依据，:214 无可读节点时 verified=false；agent_action_chain.kt:41 同链 Finish 走完整 FinishVerifier；prompt_assembler/agent_action_chain 执行端拒绝禁用工具且提示词不列禁用名。

### A7. 剪贴板敏感标记与清除

- 来源：bundle_local_bridge_executor_input, bundle_local_ui_settings_readiness, bundle_local_ui_main_chat
- 位置：src/app/src/main/java/com/aiou/agent/input/android_text_sinks.kt:489; src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:975; src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:782
- 优先级：MEDIUM
- 详细判断理由：粘贴文本、Token、任务摘要三写入点均无敏感标记且不清除（Main 的 1.5s 清除仅清 UI 状态，精查已纠正）。修复便宜明确。
- 修复说明：android_text_sinks.kt:489、AgentSettingsActivity.kt:975、MainActivity.kt:782 三处 setPrimaryClip 在 API33+ 加 EXTRA_IS_SENSITIVE；粘贴回读后仅当剪贴板仍为本内容时清除；Token 复制设定时自动清除并在 UI 提示。

### A8. BLE 会话幂等与连接清理

- 来源：bundle_local_bridge_executor_input, bundle_local_host_scripts_e2e
- 位置：src/app/src/main/java/com/aiou/agent/bridge/ble_gatt_transport.kt:434; src/app/src/main/java/com/aiou/agent/bridge/ble_bridge_session.kt:65; scripts/hid_client.py:353; scripts/hid_client.py:156
- 优先级：MEDIUM
- 详细判断理由：GATT 回复超时自动重发非幂等动作（固件无去重）、鉴权失败不关已建 GATT 连接、hid_client 异常 release 绕 in_mode、接收侧 readline 无界。
- 修复说明：ble_gatt_transport.kt:434 非幂等动作超时不自动重发（或引入固件端 id 去重）；ble_bridge_session.kt:65 鉴权失败 finally 关 GATT；hid_client.py:353 release 走 in_mode 且错误上报；:156 readline 上限与协议错误后重置连接。

### A9. 设置写入一致性与静默失败

- 来源：bundle_local_ui_settings_readiness, bundle_global_system_properties
- 位置：src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1659; src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:832; src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1851; src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1485; src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1374; src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:583; src/app/src/main/java/com/aiou/agent/agent/local_agent_store.kt:18
- 优先级：MEDIUM
- 详细判断理由：整表替换无版本/CAS 致 UI/API/探测三方后写者胜均回成功；快捷偏好失败不回滚、恢复后断开失败残留旧配置、清空记录无捕获、步数非法静默重置 256、修复分发与主页分叉、VLM 探测期可并发写表。
- 修复说明：配置写入口统一串行化并加版本/CAS（LocalAgentStore.update 比较版本才提交）；AgentSettingsActivity.kt:1659 修复分发与 MainActivity 共用单一分发器并处理 focusSection；:832 快捷偏好失败回滚 UI；:1851 恢复后断开失败阻断后续保存；:1485 清空记录 try/catch 收口；:583 非法输入显式报错；:1374 探测期间锁定编辑与删除。

### A10. 主线程解密与同步写移出

- 来源：bundle_local_ui_main_chat, bundle_local_ui_settings_readiness, bundle_local_agent_host_vlm_storage
- 位置：src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:526; src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:998; src/app/src/main/java/com/aiou/agent/agent/local_agent_controller.kt:72
- 优先级：MEDIUM
- 详细判断理由：onResume 主线程同步解密整包、开放 API 保存主线程整表加密写回读、每步多次全量解密解码，均为确定性主线程/热路径成本。
- 修复说明：MainActivity.kt:526 与设置页加载/保存改 Dispatchers.IO 并以缓存快照供 UI 渲染；local_agent_controller.kt:72 每步 loadMemory 改用运行时内存态，落盘只在变更步执行。

### A11. 聊天主界面状态正确性

- 来源：bundle_local_ui_main_chat
- 位置：src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:84; src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:713; src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:74; src/app/src/main/java/com/aiou/agent/ui/chat_stream_renderer.kt:158
- 优先级：MEDIUM
- 详细判断理由：Toast 清除不清除 message 复活横幅、digest 不含内容更新致陈旧不刷新、pending 权限状态仅实例字段进程死亡丢失、聊天流全量重建强制滚底且长文本无截断。
- 修复说明：MainActivity.kt:84 清除时同步清 message；:713 digest 纳入内容版本/步文本哈希；:74 pendingGoal/autoStandby 入 savedState 或持久化；chat_stream_renderer.kt:158 单条长文本截断与增量追加、非底部时不强制滚底。

### A12. VLM 调用边界与超时

- 来源：bundle_local_agent_host_vlm_storage, bundle_followup_q_system_properties_01
- 位置：src/app/src/main/java/com/aiou/agent/agent/vlm_client.kt:51; src/app/src/main/java/com/aiou/agent/agent/vlm_probe.kt:261; src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt:65; src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt:65
- 优先级：MEDIUM
- 详细判断理由：响应体无上限整包读入内存、HTTP400 一律判非多模态、TIME 只步首检查（f_agent_host_vlm_11 与 f_followup_sys01_01 同位置同根因合并）。精查 q01 确认 fail-closed 且无迟到重放，仅超预算量级问题。
- 修复说明：vlm_client.kt:51 响应体流式上限（如 2MiB 超限报错）；vlm_probe.kt:261 区分 400 子因（图片不支持/鉴权/参数）；local_agent_runtime.kt:65 decide 接收 remaining budget 并在步内生效 deadline。

### A13. 配置、记忆与档案上界

- 来源：bundle_local_agent_host_vlm_storage, bundle_local_api_openapi
- 位置：src/app/src/main/java/com/aiou/agent/agent/local_agent_store.kt:36; src/app/src/main/java/com/aiou/agent/agent/agent_config.kt:86; src/app/src/main/java/com/aiou/agent/agent/agent_config.kt:140; src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:620
- 优先级：MEDIUM
- 详细判断理由：持久记忆无条数/长度上限可由模型 remember 撑大、VLM 档案数量与字段长无上限、历史保留数值无上界且恢复不完整校验、noteEntries 不在 equals 致快照自检漏检。
- 修复说明：local_agent_store.kt:36 remember 上限（条数/单条长/总长）；open_api_controller.kt:620 档案数量与字段长上限；agent_config.kt:86 历史保留数值封顶并在 restore 时全量校验；:140 TaskRecord.equals 纳入 noteEntries。

### A14. 任务 ID 与路径拼装校验

- 来源：bundle_local_agent_host_vlm_storage, bundle_local_api_openapi, bundle_local_host_scripts_e2e
- 位置：src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:505; src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:532; tests/e2e/harness_api.py:171
- 优先级：LOW
- 详细判断理由：taskId 未做路径包含校验即拼任务目录、runtime-logs 的 task_id 未校验 ./..、harness task_id/log_id 未 URL 编码拼路径。修法为白名单/编码，范围小。
- 修复说明：runtime_log_store.kt:505 与 open_api_controller.kt:532 task_id 限 UUID/白名单并校验规范化包含关系；harness_api.py:171 path 段 urllib quote。

### A15. 开放 API 边界与错误处理

- 来源：bundle_local_api_openapi
- 位置：src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:401; src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:551; src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:89; src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:257; src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:330; src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:110; src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:331
- 优先级：MEDIUM
- 详细判断理由：语义滑动时长未校验、管理写接口未入闸、500 回显底层 message、serve 异常空响应、原子共用 gate owner、空路径绕过方法门禁、边界路径缺回归测试。
- 修复说明：open_api_controller.kt:401 校验 duration_ms 范围（与固件钳制对齐）；:551 管理写 busy 时拒绝或入闸；:89 错误响应只回类型码不回 message；open_api_http.kt:257 serve 异常写 500 再关连接；:330 原子 owner 改唯一值；:110 空路径回 405；open_api_server_test.kt 补上述边界用例。

### A16. 语音协调器状态机修复

- 来源：bundle_local_voice_asr_tts
- 位置：src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:458; src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:215; src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:339; src/app/src/main/java/com/aiou/agent/voice/phone_mic_capture.kt:222; src/app/src/main/java/com/aiou/agent/voice/voice_codec.kt:95; src/app/src/main/java/com/aiou/agent/voice/tts_controller.kt:177; src/app/src/main/java/com/aiou/agent/voice/standalone_voice_runtime.kt:72; src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:35; src/app/src/main/java/com/aiou/agent/voice/phone_mic_capture.kt:201
- 优先级：MEDIUM
- 详细判断理由：九条均为协调器/编解码确定性缺陷：空帧无条件复位、播报中守卫缺失、权限迟到授权丢上下文、手机麦阻塞 read 无打断、组装器无重同步、代际竞态、3 秒超时孤儿静音、取消词子串误伤、前台类型降级失败忽略。f_voice_04 滞留量级需真机校准但缺陷存在性已确认。
- 修复说明：voice_dialog_coordinator.kt:458 空帧复位加任务/播报态守卫，:215 手动/重开补 SPEAKING 守卫，:339 权限超时保留追问上下文，:35 取消词改短指令精确匹配；phone_mic_capture.kt:222 注册打断并加协调器看门狗，:201 降级失败上报；voice_codec.kt:95 序号回绕/丢包重同步且截断整句丢弃；tts_controller.kt:177 起播与代际检查原子化；standalone_voice_runtime.kt:72 超时后取消排队任务。

### A17. 调试入口收口（testapp 广播与 debug 接收器）

- 来源：bundle_local_testapp_android, bundle_local_app_build_manifest_debug
- 位置：src/testapp/src/main/java/com/aiou/testapp/BroadcastAuthorization.kt:12; src/app/src/debug/java/com/aiou/agent/bridge/BleHidDebugReceiver.kt:209
- 优先级：MEDIUM
- 详细判断理由：testapp 调试广播无调用方鉴权且 DUMP_UI 无脚本消费者；debug BleHidDebugReceiver 命令面含任意 GATT 透传、exec:apply_config 可改作用域与密钥、exec:text 原文进 logcat。均为 debug 面但同机任意应用可达。
- 修复说明：BroadcastAuthorization.kt:12 增加调用方校验（getSendingUid/签名或 adb shell uid，须真机验证与 e2e 兼容后定型），无消费者则删 DUMP_UI；BleHidDebugReceiver.kt:209 缩命令面：去任意透传、apply_config 限本机确认、exec:text 脱敏不进 logcat。

### A18. 主机脚本注入与 Token 卫生

- 来源：bundle_local_host_scripts_e2e
- 位置：scripts/hid_client.py:119; scripts/hid_client.py:407; tests/e2e/adb_common.py:86; scripts/hid_client.py:274
- 优先级：MEDIUM
- 详细判断理由：HID_TOKEN 未净化嵌入 hello 行协议可注入额外命令、Token 经命令行参数暴露 ps/历史、设备 shell 字符串未净化拼接、NaN 坐标相对路径静默钳满量程。
- 修复说明：hid_client.py:119 hello 前拒绝空白/控制字符；:407 Token 仅经环境变量或文件传入；adb_common.py:86 shell 参数统一 shlex.quote + int 强转；hid_client.py:274 非有限数坐标统一拒绝。

### A19. 回归框架可靠性

- 来源：bundle_local_host_scripts_e2e
- 位置：scripts/fetch_asr_models.py:127; scripts/pack_wake_models.py:104; tests/e2e/adb_common.py:45; tests/e2e/run_regression.py:286; tests/e2e/run_regression.py:281; tests/e2e/run_regression.py:402; tests/e2e/run_regression.py:357; tests/e2e/flow_benchmark.py:179; scripts/hid_client.py:404
- 优先级：MEDIUM
- 详细判断理由：DEV_TEST 恢复只覆盖快照键且失败静默、急停被二次 get_task 门控（清理失败时任务在机上续跑）、forward 不回收、单场景异常白名单过窄、验证图无校验、.so 只验存在、下载无上限整读、adb 目标未钉死、模块文档过期。
- 修复说明：run_regression.py:286 恢复全键回读校验失败显式 FAIL；:281 stop 无条件先发再查状态；:402 finally 回收 forward；:357 异常分类扩 ValueError/UnicodeDecodeError；flow_benchmark.py:179 图结构 schema 校验；fetch_asr_models.py:127 .so 验哈希；pack_wake_models.py:104 下载流式按上限；adb_common.py:45 钉死 serial 并友好报错；hid_client.py:404 补模块文档改过期项目名。

### A20. 胶囊生命周期与捕获串行化

- 来源：bundle_local_service_capture_observer
- 位置：src/app/src/main/java/com/aiou/agent/service/edge_capsule_overlay.kt:575; src/app/src/main/java/com/aiou/agent/service/edge_capsule_overlay.kt:567; src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:198; src/app/src/main/java/com/aiou/agent/service/accessibility_ui_observer.kt:240; src/app/src/main/java/com/aiou/agent/service/edge_capsule_overlay.kt:479
- 优先级：MEDIUM
- 详细判断理由：胶囊 destroy 不取消收集协程致重绑叠加泄漏、隐藏 60ms 等待结果被忽略、按需截图无串行化可双拍绕节拍、@编号目标用缓存快照仅校验包名致同包页面变化误点、胶囊控制器无测。
- 修复说明：edge_capsule_overlay.kt:575 destroy 取消 scope；:567 等待隐藏完成信号后截图；AiOuAccessibilityService.kt:198 captureOnDemandShot 加互斥串行；accessibility_ui_observer.kt:240 resolveTarget 校验 contentSignature；补胶囊窗口托管/拖拽/销毁 Robolectric 测试。

### A21. 观察面与自愈健壮性

- 来源：bundle_local_service_capture_observer, bundle_local_ui_settings_readiness
- 位置：src/app/src/main/java/com/aiou/agent/service/call_screen_detector.kt:48; src/app/src/main/java/com/aiou/agent/service/seamless_recovery.kt:116; src/app/src/main/java/com/aiou/agent/service/accessibility_self_heal.kt:62; src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:249; src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:161; src/app/src/main/java/com/aiou/agent/ui/readiness_checkup.kt:40
- 优先级：LOW
- 详细判断理由：来电检测宽松匹配误判、自愈上限被连接成功即重置、重绑忽略 putString 返回值、截图主路径异常直穿、secure 残留标志永久为真、ReadinessInput 能力默认 true 的 fail-open 契约。
- 修复说明：call_screen_detector.kt:48 收紧活动窗口与包名精确匹配；seamless_recovery.kt:116 稳定连接持续后才重置计数；accessibility_self_heal.kt:62 检查写入返回值；AiOuAccessibilityService.kt:249 异常分类返回 Failed；:161 安全窗标志加包名/时效；readiness_checkup.kt:40 默认 false 并审计全构造点。

### A22. 固件协议健壮性

- 来源：bundle_local_firmware_hid_bridge
- 位置：src/firmware/hid_bridge/ble_hid.h:32; src/firmware/hid_bridge/hid_bridge.ino:606; src/firmware/hid_bridge/voice_service.h:237; src/firmware/hid_bridge/hid_bridge.ino:802
- 优先级：MEDIUM
- 详细判断理由：首绑 Just-Works 即永久 owner 无带外确认、Wi-Fi 未鉴权 hello 触发全局 releaseAll、唤醒模型恰 13 才注册、看门狗仅 loop 顶复位双 5s hold 可超 8s。精查系统 q03 确认组合窗口可达。
- 修复说明：ble_hid.h:32 首绑须 BOOT 键确认后锁 owner；hid_bridge.ino:606 未鉴权失败仅关本通道不全局 release；voice_service.h:237 有几注册几（≥1 可用）并在 status 暴露计数；:802 命令队列分段喂狗避免累计超窗。

### A23. 双桩收敛与探针假绿修复

- 来源：bundle_local_host_unit_tests_probes, bundle_local_testapp_android, bundle_local_agent_decision_loop, bundle_local_bridge_executor_input
- 位置：tests/unit/test_ble_gatt_uuid_contract.py:59; tests/unit/test_testapp_broadcast_access.py:32; tests/unit/hid_session/arduino_stubs.h:226; tests/unit/hid_session/BLE.h:104; tests/unit/hid_session/BLE.h:226; tests/unit/firmware_stubs/esp_ota_ops.h:105; src/testapp/src/test/java/com/aiou/testapp/TestBroadcastAccessTest.kt:53; src/app/src/test/java/com/aiou/agent/agent/HardStopTest.kt:65; src/app/src/main/java/com/aiou/agent/bridge/ble_gatt_transport.kt:136
- 优先级：MEDIUM
- 详细判断理由：精查 q_evolution_03/q_architecture_04：23 项差异 12 项咬合，Preferences.phone 后门与 reportMap 零断言为实际假绿；清单缺失门禁空过、语音字节单侧比对、OTA 桩放行越界写、HardStopTest 全局污染、生产 GATT/IME 桥无直测。ESP OTA 拒绝断言在生产层已单源，该子项实际影响已收窄（见全局回判）。
- 修复说明：以 firmware_stubs 为基底做共享超集桩：删 Preferences.phone 后门改纯 ns 存储、补 reportMap 断言、esp_ota_ops 拒越界/乱序、两套探针编译矩阵回归；test_testapp_broadcast_access.py:32 清单缺失 fail-closed；test_ble_gatt_uuid_contract.py:59 双侧比对语音字节；HardStopTest.kt:65 还原单例；为 GATT 传输与 IME 桥补生产路径单测。

### A24. 测试覆盖缺口补齐

- 来源：bundle_local_ui_main_chat, bundle_local_ui_settings_readiness, bundle_local_agent_host_vlm_storage, bundle_local_host_unit_tests_probes, bundle_local_testapp_android
- 位置：src/app/src/test/java/com/aiou/agent/ui/OmniVisualAndEndToEndTest.kt:78; src/app/src/test/java/com/aiou/agent/ui/OmniVisualAndEndToEndTest.kt:185; src/app/src/test/java/com/aiou/agent/ui/ReadinessCheckupTest.kt:188; src/app/src/main/java/com/aiou/agent/agent/agent_backup.kt:19; tests/unit/pairing_window_probe.cpp:17; src/testapp/src/test/java/com/aiou/testapp/TestBroadcastAccessTest.kt:22
- 优先级：MEDIUM
- 详细判断理由：UI 测试全锁 sdk32 无 API33/35 路径、截图测试无像素断言、设置修复分发与剪贴板无测、备份边界与探测超时缺测、pairing/wake 探针纯 assert 在 NDEBUG 恒真、testapp 多页面无 Robolectric 覆盖。
- 修复说明：OmniVisualAndEndToEndTest.kt:78 加 sdk33/35 配置档；:185 截图测试加像素/尺寸断言；ReadinessCheckupTest.kt:188 补修复分发与剪贴板断言；agent_backup 边界与 vlm_probe 超时参数化用例；pairing_window_probe.cpp:17 assert 改 CHECK+exit；testapp 补深链路由与主要页面分支用例。

### A25. task 引擎校验与锁域（经上游模板仓）

- 来源：bundle_local_repo_task_lifecycle
- 位置：.repo_template/scripts/repo_task/store.py:181; .repo_template/scripts/repo_task/lifecycle.py:1625; .repo_template/scripts/repo_task/documents.py:159; .repo_template/scripts/repo_task/store.py:499; .repo_template/scripts/repo_task/lifecycle.py:1431; .repo_template/scripts/repo_task/store.py:902; .repo_template/scripts/repo_task/documents.py:171; .repo_template/scripts/repo_task/lifecycle.py:1704
- 优先级：MEDIUM
- 详细判断理由：六态交叉校验缺口、rewind 删分支未验归属、atomic_write 父路径软链可逸出仓界、owner 读取静默替换非法 UTF-8、finish 锁域与 drop/edit 不一致、全量扫描热路径、chmod 失败吞没、docstring 误置。修复通道见 D8。
- 修复说明：store.py:181 补 slug/未知键/字段交叉校验；lifecycle.py:1625 rewind 前校验 branch tid 前缀；documents.py:159 拒绝父路径软链；store.py:499 严格解码；lifecycle.py:1431 finish 补 control 锁或统一锁序；store.py:902 load_task 增量扫描；documents.py:171 chmod 失败上报；lifecycle.py:1704 修 docstring。经模板仓修复后 sync apply 合入。

### A26. 模板运维面修复（经上游模板仓）

- 来源：bundle_local_repo_task_ops_view
- 位置：.repo_template/scripts/repo_task/file_transaction.py:209; .repo_template/scripts/repo_task/view_server.py:337; .repo_template/scripts/repo_task/view_static/board.js:835; .repo_template/scripts/repo_task/integration.py:548; .repo_template/scripts/repo_task/integration.py:1461; .repo_template/scripts/repo_task/commit_txn.py:617
- 优先级：MEDIUM
- 详细判断理由：文件事务回滚由未校验 journal 驱动删除与 git reset、看板令牌静态明文比较、CAT 直解白屏、prune 结果不查、pairwise 反复 spawn、commit 吞错误详情。修复通道见 D8。
- 修复说明：file_transaction.py:209 journal 路径与参数校验后才回滚；view_server.py:337 令牌常量时间比较且非 loopback 强制条件；board.js:835 CAT 兜底；integration.py:548 检查 prune 结果；:1461 祖先判定批量化；commit_txn.py:617 透传真实失败原因。经模板仓修复后 sync apply 合入。

### A27. 模板同步与清理修复（经上游模板仓）

- 来源：bundle_local_template_sync_migrations, bundle_local_template_tests_docs_skills_misc, bundle_local_docs_tasks_early
- 位置：.repo_template/scripts/template_sync/apply.py:298; .repo_template/scripts/template_sync/skills_links.py:50; .repo_template/scripts/template_sync/shared_files.py:361; .repo_template/scripts/template_sync/entity_storage_migration.py:2713; .repo_template/scripts/template_sync/shared_files.py:435; .repo_template/scripts/template_sync/apply.py:278; .repo_template/scripts/template_sync/entity_created_at_migration.py:53; .repo_template/scripts/template_sync/reviews_migration.py:90; .repo_template/scripts/repo_cleanup.py:766; .repo_template/scripts/repo_cleanup.py:587; .repo_template/scripts/render_review_prompts.py:177; .repo_template/scripts/render_review_prompts.py:108; .repo_template/scripts/md_format.py:137; .repo_template/scripts/skill_registry.py:317; .repo_template/scripts/export_template.py:105; .repo_template/hooks/pre-commit:66; docs/tasks/t0001_agent_runtime/review_general.md:4
- 优先级：MEDIUM
- 详细判断理由：manifest 直写可覆盖仓外软链目标、skill 占位修复死结、MCP 解析失败仍报成功、外部引用回写已删文件、cleanup 免凭证 apply 与越界放行、render 边界校验缺失、md_format 回滚静默跳过、registry 非原子写、export_template 无受控环境、pre-commit 异常不 fail-closed；review 页头死链根因为渲染模板目录名生成错误（历史文件本身由 R1 冻结）。修复通道见 D8。
- 修复说明：apply.py:298 manifest 走原子写+软链目标边界校验；skills_links.py:50 普通文件占位转软链修复；shared_files.py:361 MCP 解析失败硬失败；entity_storage_migration.py:2713 删除后不回写；repo_cleanup.py:766 plan-token 必填、:587 越界路径拒绝删除；render_review_prompts.py:177/108 路径边界与大小写折叠并修页头模板目录名；md_format.py:137 回滚失败 fail-closed；skill_registry.py:317 原子写；export_template.py:105 纳入受控 git 环境与超时；hooks/pre-commit:66 单行 fail-closed；apply 门禁补同步迁移直接覆盖（:278）。经模板仓修复后 sync apply 合入。

### A28. 现行文档修复与漂移门禁

- 来源：bundle_local_docs_current_root, bundle_local_docs_tasks_late, bundle_local_docs_tasks_early, bundle_local_template_tests_docs_skills_misc, bundle_local_host_unit_tests_probes, bundle_local_agent_host_vlm_storage
- 位置：docs/handoff.md:9; README.md:31; docs/specs/standalone_voice_assistant.md:18; docs/blueprint/testing.md:46; docs/blueprint/architecture.md:50; .gitignore:17; docs/tasks/t0131_multi_vlm_profiles_and_multimodal_probe/task.md:31; docs/tasks/t0007_screen_share_launch_consent/task.md:25; .repo_template/docs/usage.md:110; .repo_template/skills/repo-cleanup/SKILL.md:16; tests/unit/test_docs_consistency.py:64; src/app/src/main/java/com/aiou/agent/agent/vlm_profile.kt:11
- 优先级：MEDIUM
- 详细判断理由：handoff 落后主干、README 暴露面表述弱于 0.0.0.0 决策、spec 唤醒词与单板形态过时、test_cmd 硬编码本机路径、architecture 路径不存在、.gitignore 只盖单一 secrets 路径、VLM 模板双口径、done 契约被取代未标记、usage 计数与 skill 死引用、handoff 测试依赖本地 ref 硬编码措辞、spec 模板口径未同步 OpenCodeGo。精查 q_evolution_04 裁定门禁只覆盖现行层。
- 修复说明：更新 handoff 至当前 HEAD 并在 test_docs_consistency.py 加现行层相对链接存在性 + handoff 距 HEAD 阈值校验（祖先成立且距离≤小阈值，非严格相等，handoff 措辞断言改结构断言）；README:31 与 spec:18 对齐 0.0.0.0 全接口绑定决策与现行双形态/唤醒词；testing.md:46 改环境变量路径；architecture.md:50 修路径与 findings 旧标识；.gitignore:17 补 secrets.h 模式覆盖；vlm_profile 口径以代码三模板为准同步 blueprint/spec 与 t0131 注记；t0001/t0007/t0043 task.md 只加 superseded 横幅不改正文；usage.md:110 与 repo-cleanup SKILL.md:16 修计数与章节引用。

### A29. 工具链供应链钉死

- 来源：bundle_local_app_build_manifest_debug, bundle_local_firmware_hid_bridge, bundle_global_evolution
- 位置：src/settings.gradle.kts:3; src/firmware/build.sh:30; src/build.gradle.kts:2
- 优先级：LOW
- 详细判断理由：第三方镜像排官方仓库前、wrapper 无 checksum、无 verification-metadata/锁文件；build.sh 不钉 ESP core 版本；三轨治理不一致且无升级预演门。版本本身新旧由 R2 处置，本项只做可复现钉死。
- 修复说明：settings.gradle.kts:3 官方仓库优先或镜像一致性说明 + gradle wrapper checksum 锁定 + verification-metadata；src/firmware/build.sh:30 FQBN 钉 esp32:esp32@4.0.0；testing.md 补版本矩阵与升级预演步骤。

### A30. 备份格式参数自描述

- 来源：bundle_global_evolution
- 位置：src/app/src/main/java/com/aiou/agent/agent/agent_backup.kt:15
- 优先级：MEDIUM
- 详细判断理由：备份头未写 PBKDF2 迭代数/盐长/密钥长而硬编码，未来硬化参数即断旧备份；快照 decode 仅 2..3 且强转假设，无旧版金标准夹具。演进风险真实但非当前故障。
- 修复说明：agent_backup.kt:15 新备份头写入 KDF 参数与格式版本，解码按头参数；AgentState decode 对必填字段给明确损坏错误而非强转崩溃；补旧版备份/快照金标准夹具测试。

### A31. 性能全量扫描收口

- 来源：bundle_local_agent_host_vlm_storage, bundle_local_service_capture_observer, bundle_local_agent_decision_loop, bundle_local_ui_settings_readiness
- 位置：src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:439; src/app/src/main/java/com/aiou/agent/service/observation_indexer.kt:147; src/app/src/main/java/com/aiou/agent/agent/step_memory_ledger.kt:167; src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1004
- 优先级：LOW
- 详细判断理由：超配额每步全量扫描并整文件重写活跃任务日志、索引方位判定 O(n²) 每步重复、步骤胶囊每步全量重渲染无上限、分组摘要每发射全量重建。精查 q02 确认 supralinear 结构存在但默认负载不可感，本项按低优先性能收口。
- 修复说明：runtime_log_store.kt:439 配额内增量索引、超配额按任务淘汰不整文件重写活跃日志；observation_indexer.kt:147 方位判定缓存与节点上限；step_memory_ledger.kt:167 胶囊增量渲染设条数上限；AgentSettingsActivity.kt:1004 分组摘要按状态 diff 更新。

### A32. 巨类前置切口抽取（随收口改造）

- 来源：bundle_local_agent_host_vlm_storage, bundle_local_ui_settings_readiness, bundle_local_repo_task_ops_view
- 位置：src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:93; src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:184; .repo_template/scripts/repo_task/integration.py:1
- 优先级：LOW
- 详细判断理由：精查 q_architecture_04 确认切口 21 个（Host7/Settings10/integration4）按职责拆，且 ExecutionGate/SettingsRepository 为 A1/A9 收口的前置条件；但全量拆分成本高，不单独立项——本项只做前置切口抽取，与 A1/A9 同批实施，integration.py 部分随 D8 上游通道。
- 修复说明：先抽 ExecutionGate（task/atomic/ota 共享原语）与 SettingsRepository（配置写服务单一入口），巨类保留门面委托；integration.py 按 start/integrate 职责拆模块（经模板仓）；切口外不做纯形式拆分。

### A33. 界面细节与无障碍

- 来源：bundle_local_ui_main_chat, bundle_local_agent_decision_loop, bundle_local_agent_host_vlm_storage
- 位置：src/app/src/main/java/com/aiou/agent/ui/chat_stream_renderer.kt:793; src/app/src/main/res/values/colors.xml:2; src/app/src/main/res/layout/activity_main.xml:35; src/app/src/main/java/com/aiou/agent/agent/agent_observation_runtime.kt:193; src/app/src/main/java/com/aiou/agent/agent/task_notebook.kt:11; src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:350
- 优先级：LOW
- 详细判断理由：日间主题主按钮对比度 2.38/弱化文字 2.92 未达 AA、顶栏徽章 24dp 且 TextView 无按钮语义、小账本子串高亮误命中否定语义、AvoidGuard 链内不计数、NotebookSnapshot 平行列表易错位、Latch 超时结果被忽略。
- 修复说明：values/colors.xml:2 调整主按钮与弱化文字色满足 AA；activity_main.xml:35 徽章增高并补按钮语义/contentDescription；chat_stream_renderer.kt:793 高亮改结构化匹配；agent_observation_runtime.kt:193 链内逐步记录 Avoid；task_notebook.kt:11 entries 并入快照相等与单一列表；runtime_log_store.kt:350 检查 Latch 超时结果。

### A34. 测试 App 页面健壮性

- 来源：bundle_local_testapp_android
- 位置：src/testapp/src/main/java/com/aiou/testapp/TestHomeActivity.kt:57; src/testapp/src/main/java/com/aiou/testapp/TestWebActivity.kt:27; src/testapp/src/main/java/com/aiou/testapp/TestInputProbeActivity.kt:62; src/testapp/src/main/java/com/aiou/testapp/TestAdvancedListActivity.kt:60
- 优先级：LOW
- 详细判断理由：深链只按 host 分发未验 scheme/action 且 host 契约不完整、WebView 未做文件/导航加固且清理缺失、输入探针主线程同步写无限增长、高级列表下拉刷新绕 80 项上限。
- 修复说明：TestHomeActivity.kt:57 校验 scheme/action 并补全 host 契约；TestWebActivity.kt:27 显式文件/内容访问设置与销毁清理；TestInputProbeActivity.kt:62 异步落盘加轮转上限；TestAdvancedListActivity.kt:60 下拉追加共用 80 项上限。

### A35. 死代码清理

- 来源：bundle_local_agent_decision_loop, bundle_local_ui_main_chat, bundle_local_host_unit_tests_probes
- 位置：src/app/src/main/java/com/aiou/agent/agent/semantic_actions.kt:99; src/app/src/main/res/values/colors.xml:5; tests/unit/firmware_sketch_probe.cpp:157
- 优先级：LOW
- 详细判断理由：无消费者成员 DEFAULT_CONTENT_REDEFINED 与 diff 字段、四个无引用颜色 token、探针死场景 unauthenticated_overflow。删除成本近零、收益为防漂移。
- 修复说明：semantic_actions.kt:99 删无消费者成员与字段；values/colors.xml:5 删四 token；firmware_sketch_probe.cpp:157 删除或接回 Python 引用的死场景。

## 不采纳项

### R1. 历史存档冻结不回写

- 来源：bundle_local_docs_tasks_early, bundle_local_docs_tasks_late, bundle_local_docs_current_root
- 位置：docs/tasks/t0001_agent_runtime/review_general.md:28; docs/tasks/t0034_esp32_mic_wake_ble_audio/progress.md:65; docs/tasks/t0005_app_capture_resilience/progress.md:33; docs/tasks/t0062_app_unit_test_boundaries/task.md:1; docs/tasks/t0136_risk_handoff_classification_edges/handoff.json:12; docs/tasks/t0127_dual_peripheral_mic_and_micless/progress.md:123; docs/tasks/t0133_vlm_probe_cancel_and_profile_edit_ui_coverage/progress.md:37; docs/tasks/t0118_ble_hogp_reconnect_and_hid_readiness_split/progress.md:96; docs/tasks/t0141_handoff_stale_branch_gate_failure/task.md:5; docs/reviews/review_20261203_development_rules/review_development_rules.md:11
- 优先级：MEDIUM
- 详细判断理由：精查 q_evolution_04 确认政策应为历史只加 superseded/迁移注记不回写正文（现行层门禁由 A28 覆盖）。本项均为历史 task/既往 review 的证据锚、占位残留、路径失效与回执中间态：修复无现行收益且改写历史回执有证据风险。被现行引用的过时结论已由 A28 注记与口径修正处置，不在此重复。

### R2. 工具链大版本升级本身

- 来源：bundle_local_app_build_manifest_debug
- 位置：src/build.gradle.kts:2
- 优先级：LOW
- 详细判断理由：AGP/Kotlin/Gradle 停留在 2024 版本带且 suppressUnsupportedCompileSdk 压制告警属实，但无构建故障证据；大版本升级的回归成本高于当前收益。供应链钉死与版本治理已由 A29 覆盖，本项不采纳纯升级。

### R3. 文档全文去重重构

- 来源：bundle_local_docs_current_root
- 位置：README.md:29
- 优先级：LOW
- 详细判断理由：开放 API 与风险拦截多处全文重复属实，但全文去重需重排 README/blueprint/spec/guides 四处权威，成本高且易引入新漂移；风险表述已由 A28 按决策对齐单一来源修正。单一权威原则作为后续增量约束保留，不做本次重构。

### R4. 看板 CSP 单独改造

- 来源：bundle_local_repo_task_ops_view
- 位置：.repo_template/scripts/repo_task/view_server.py:297
- 优先级：LOW
- 详细判断理由：看板 CSP 放行 unsafe-inline 属实，但默认仅 loopback、会话 token 门禁、服务端转义与前端无 innerHTML 拼数据，单独 nonce 改造收益低。若将来启用非 loopback，应随 A26 的 token 收口一并评估 CSP，不单独立项。

### R5. 流程分域 finding 无独立修复对象

- 来源：bundle_global_strategy
- 位置：docs/reviews/review_20261209_231201/\_meta/repository_summary.md:74
- 优先级：MEDIUM
- 详细判断理由：backlog 领域混杂（运行时/主机脚本/模板工具链/历史文档）属处置编排问题，已被本决策文档按主题分域（A/D/R 与 D8 通道）吸收，无独立代码或文档修复对象，不另立项；其优先级建议体现在本文件排序中。
