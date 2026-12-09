# bundle_global_evolution

## Summary

演进判断（精查回判后）：恢复路径强弱不一且与升级路径不对齐；四问回判中三问confirmed、一问needs_user。正面：加密快照原子写+回读自检、口令备份与Keystore设备密钥解耦、固件双槽OTA pending_verify回滚、模板同步单FileTransaction+干净树/expected-commit预检，均有源码证据。(1)备份/快照：aiou-agent-backup-v1标记存在，但PBKDF2迭代数600000/盐长/密钥长未写入文件而硬编码，未来硬化上调迭代数时旧备份将以错误口令或损坏误报失效；AgentState decode仅接受2..3且后加字段靠has()默认值、必填字段靠get()+as强转，无旧版金标准夹具证据。此项与问题回判无关、保持Medium（f_global_evolution_01）。(2)OTA与烧录：OTA防传输损坏与启动失败回滚，但无镜像签名/版本单调性（f_firmware_03），主机flash刷后无回读校验（f_hoste2e_01 High）、备份直写可摧毁既有好备份（f_hoste2e_02）；OTA适合完整性升级、不适合作为可信升级通道，烧录回滚源本身需先原子化。(3)HID_TOKEN（q_evolution_01=needs_user）：精查确认机制与耦合无争议——无NVS存储、无运行时轮换/双口令/epoch，核心耦合3处（设备镜像、APK内置资产、手机加密配置）加构建源头secrets.h为必改第4点，启用host Wi-Fi调试客户端时local.properties/env为条件第5点，unpair仅清owner/bonds不换口令。但分发形态与token共享范围仓内不可裁定（缺口A分发接收方、B共享范围、C单设备撤销粒度与Wi-Fi debug出机面，耦合f_firmware_01/03、f_hoste2e_09、f_appbuild_05与f_global_evolution_02），故f_global_evolution_02保持Medium不降级、按秘密件管理APK内置镜像，不以假设个人侧载降级；用户明示对外分发、批次/全局共享或要求单体撤销任一成立时，须口令epoch/双口令窗口改造，评级上调待裁定后执行。(4)工具链三轨：Android冻结2024带（AGP 8.5.2/Kotlin 1.9.24/Gradle 8.7）以suppressUnsupportedCompileSdk压制compileSdk 35告警、wrapper无checksum/无锁文件（f_appbuild_08/09）；ESP32声明esp32:esp32@4.0.0却在build.sh FQBN中不钉版本（f_firmware_07）；模板Python单一定义>=3.15.2、低版本SystemExit(2)。问题不在版本号新旧，而在无版本矩阵预演与升级演练门（f_global_evolution_03保持Low）。(5)模板通道（q_evolution_02=confirmed，时效子项insufficient作限制保留）：.repo_template整树硬同步、AGENTS明文仅模板演进时修改且缺陷不自改不绕过、t0029/t0090回执实证上游修复随同步进入且本仓零实现增量、apply单FileTransaction为唯一写入口——模板缺陷代码修复的唯一持久通道成立，PROTECT_NAMES仅保sync_manifest/sync_policy元数据不承载代码修复，omni-bot-api手工恢复不构成例外。但通道时效/回合时长子项insufficient：仓内无SLA、无issue→fix时长台账，仅2026-12-02单日 anecdote与六次同步提交节奏，不足以证明可保证时效；临时处置边界亦无正面明文（仅禁令+上报停发+同步失败停跑）。该insufficient作为未决限制保留在本回判中：不得据通道成立推定High缺陷（f_taskops_01等）可及时收敛，apply仅跑contract测试且无同步迁移直接覆盖（f_templatesync_06）、manifest直写绕事务边界（f_templatesync_01）仍为预演强度缺口。(6)双套测试桩（q_evolution_03=confirmed）：23项逐API差异中12项咬合现有探针断言，收敛裁定为逐子系统超集合并而非任一套整套胜出，时机为独立分阶段清理task（阶段1 additive共享超集头、阶段2 Preferences纯存储+改写session播种），不顺带下次固件改动捆绑，C++17多TU与C++20单TU编译矩阵可共存。(7)文档门禁（q_evolution_04=confirmed）：新增链接存在性与handoff新鲜度门禁归消费仓tests/unit/test_docs_consistency.py（经testing.md test_cmd运行），不归模板pre-commit/md_format/contract套件；覆盖仅现行层（抽样20文件9条相对链接0失效，正文手写路径architecture.md:50一处失效），历史层docs/tasks/\*\*与docs/reviews/review\_\*/\*\*合计444项（125+108+211，单位不一）只加superseded/迁移注记不回写正文。但历史不回写政策当前无统一明文须落字（写入testing.md verification_notes与测试docstring），handoff新鲜度须以祖先成立且距HEAD≤小阈值、不得严格相等。

## Findings

- [Medium][85] src/app/src/main/java/com/aiou/agent/agent/agent_backup.kt:15 — 备份与快照格式参数未自描述，参数硬化或大版本升级即断旧备份/旧快照

    - ID: f_global_evolution_01; verification: static
    - Evidence: agent_backup.kt:15-17 FORMAT="aiou-agent-backup-v1"，但ITERATIONS=600_000、SALT_BYTES=16为代码常量；seal()写入的JSON仅含format/salt/payload（:24-28），open()在:35-42只校验format相等后以当前常量deriveKey（:45-46），文件中不存迭代数/盐长/密钥长，未来上调PBKDF2迭代数将使全部旧备份解密失败并误报口令错误或文件损坏（:42）; agent_state.kt:68-73 VERSION=3且decode以require(version in 2..VERSION)拒绝旧/新版本外数据；后加字段靠has()默认值兼容（:86-130），但必填字段经get()/getJSONArray与as Int/Boolean/String强转（:72,77,83-85,212-214），新增必填字段或类型变更时旧版快照将抛异常而非走显式迁移链; local_agent_store.kt:62-89,99-110 旧明文布局在首次加密快照成功后即retireLegacy清除，无双读回退期；downgrade回旧App版本时v3快照无法被旧decode读取（version上限=V3常量），跨设备恢复只能依赖用户事先导出的口令备份，而该备份的长期可读性受上一条参数硬编码制约
    - Impact: 当前参数下备份恢复闭环成立；一旦出于安全硬化上调PBKDF2参数或AgentState升至v4并改必填字段，历史备份/快照可能批量不可恢复，且失败信息误导为口令错误。演进条件：仅当参数或schema变更时触发，个人单机用户在升级前导出备份可缓解，但无金标准旧格式夹具时每次变更都靠人工推理兼容性。
    - Fix: 备份头写入算法参数（iterations/saltLen/keyLen）并按format版本分支解码，保留v1常量只读路径；AgentState新增字段一律走has()默认值并以v2/v3真实旧样本做decode金标准测试，schema大版本升级前以旧版备份做restoreBackup往返演练后再发布。

- [Medium][85] src/firmware/hid_bridge/hid_bridge.ino:47 — HID_TOKEN编译期烘焙与APK内置资产耦合，无运行时轮换/协商，口令演进成本随分发形态陡增

    - ID: f_global_evolution_02; verification: static
    - Evidence: hid_bridge.ino:47-48 HID_TOKEN为编译期宏（缺省空串），:601 Wi-Fi通道与:784 GATT控制通道均以该编译期值做hello鉴权，无运行时注入、双口令共存或epoch协商命令; scripts/sync_firmware_asset.py:54-82,146 从本地secrets.h读取HID_TOKEN并以ensure_token_baked要求镜像字节内含明文口令方能同步为APK内置OTA资产，即口令同时存在于固件镜像、APK资产与手机端加密快照配置（agent_state.kt:26 hid_token）三处; unpair路径仅清除NVS owner/bond（ble_hid.h:265-302 clearStoredOwner/unpair），不轮换HID_TOKEN；口令泄露或设备转手时无远程或本地命令使旧口令失效，必须走重编固件→重同步资产→重打包APK→更新手机配置的完整链条，任一环节脱节即hello鉴权失败
    - Impact: 精查回判needs_user后保持Medium、不以假设侧载降级：轮换一台须改4个必改点（secrets.h源头+设备镜像+APK资产+手机配置），启用host Wi-Fi调试客户端时local.properties/env为条件第5点，无双口令窗口任一脱节即hello失败。分发接收方、token共享范围、单设备撤销粒度三缺口未由用户明示前，按秘密件管理内置镜像；若任一缺口指向对外分发/批次或全局共享/单体撤销，则须升级为双口令窗口或epoch改造，评级待裁定后上调。
    - Fix: 在不改协议的前提下先补运维演练：文档化三处协同轮换步骤并以脚本原子校验镜像内口令与手机配置一致性；若进入分发形态，协议层增加口令epoch/双口令窗口（如hello接受current|next、OTA后切换）并禁止把共享明文口令烘焙进对外APK资产。

- [Low][80] src/build.gradle.kts:2 — 工具链三轨版本治理不一致（Android冻结压警告/ESP未钉死/Python高地板）且无升级预演门

    - ID: f_global_evolution_03; verification: static
    - Evidence: src/build.gradle.kts:2-3 AGP 8.5.2+Kotlin 1.9.24、gradle-wrapper.properties Gradle 8.7且无distributionSha256Sum，gradle.properties:8以android.suppressUnsupportedCompileSdk=35压制兼容告警，settings无verification-metadata/锁文件（f_appbuild_08/09）; src/firmware/build.sh:30 FQBN=esp32:esp32:esp32s3:...未带@4.0.0，而hid_bridge.ino:5与README均声明esp32:esp32@4.0.0、ble_hid.h:34的NimBLE行为假设绑定该core版本；build.sh仅在缺arduino-cli时提示安装4.0.0（:6），实际编译不校验已装core版本（f_firmware_07）; .repo_template/scripts/\_runtime.py:7-8 PYTHON_VERSION=3.15.2/MIN_PYTHON=(3,15,2)，全部模板入口经require_python()在低版本直接SystemExit(2)（:15-24），与testing.md doctor_cmd的环境变量检查、test_cmd硬编码本机绝对路径（f_docscurrent_06）并存，换机可用性无统一契约
    - Impact: 任一工具链先行升级都会以大爆炸方式暴露兼容问题：Android轨需AGP/Kotlin/Gradle/compileSdk捆绑升级，ESP轨core跳版可能静默改变BLE/SR语义，Python轨地板使既有开发机整链不可用。演进条件：版本本身新旧不是缺陷，在无矩阵预演、无锁文件与版本门禁时，升级时机被上游EOL被迫触发而非主动排期。
    - Fix: 将ESP core版本钉进FQBN或编译前校验并失败退出；Gradle wrapper加checksum锁定与依赖验证元数据；三轨各维护一张版本矩阵与一次预演构建记录，版本升级单独立task并以现有主机探针/Android测试为回归门，Python地板与doctor_cmd检查口径统一。

## questions

```json
[
  {
    "id": "q_evolution_01",
    "question": "分发形态（个人侧载单机/对外发布APK与固件）与HID_TOKEN共享范围为何？该未知直接决定f_global_evolution_02、f_firmware_01/03、f_hoste2e_09、f_appbuild_05的评级与是否必须做签名/口令轮换改造，脱离它无法给出演进优先级。",
    "units": [
      "firmware_hid_bridge",
      "host_scripts_e2e",
      "app_build_manifest_debug",
      "agent_host_vlm_storage"
    ],
    "evidence_needed": "发布渠道说明、release APK是否对外分发、内置固件资产是否随APK交付给不可信方、HID_TOKEN是否为单设备私有值还是多设备共享值。",
    "counterevidence": "仓内存在MIT LICENSE与GitHub远端、release无签名配置且minify关闭（f_appbuild_05），若实际仅个人侧载则公开仓口径高估暴露面；sync_firmware_asset对占位/过短口令已有硬门（scripts/sync_firmware_asset.py:65-82），说明已有单机自用假设的迹象。"
  },
  {
    "id": "q_evolution_02",
    "question": "`.repo_template`上游模板仓的修复权限与同步时效如何？其High缺陷f_taskops_01及f_templatesync_01/02/06在消费仓本地修改会被下次整树硬同步覆盖，须确认经模板仓修复→本仓apply单事务预演（含contract套件与同步迁移回归）为唯一持久通道，并明确通道不可用时的临时处置边界。",
    "units": [
      "template_sync_migrations",
      "repo_task_ops_view",
      "template_tests_docs_skills_misc",
      "repo_task_lifecycle"
    ],
    "evidence_needed": "上游模板仓位置与维护者、缺陷上报/修复回合时长、本仓apply预演记录（plan干净树门禁、expected-commit、回滚演练）、apply门禁为何仅跑-m contract且同步迁移在本仓无直接覆盖（f_templatesync_06）时由谁兜底。",
    "counterevidence": "apply单FileTransaction+preflight干净树+expected-commit+冲突阻断已构成强事务骨架（template_sync_migrations decisions），且sync_manifest/sync_policy受PROTECT_NAMES保护不被覆盖；上游工厂侧可能有全量测试（本仓无法核验），演进风险可能仅为通道时效而非机制缺失。"
  },
  {
    "id": "q_evolution_03",
    "question": "双套固件测试桩收敛时以哪一套语义为权威？firmware_stubs与hid_session/arduino_stubs在Preferences命名空间、BLE notify/substring键码与esp_ota写序校验上已漂移（f_hostunit_03/04/08），且Preferences特判会掩盖生产NVS隔离错误，需裁决逐子系统权威来源与收敛时机（下次固件改动时同步收敛 vs 独立清理task），否则桩语义将随生产演进继续分叉。",
    "units": [
      "host_unit_tests_probes",
      "firmware_hid_bridge",
      "bridge_executor_input"
    ],
    "evidence_needed": "两套桩各自覆盖的生产语义清单与已知差异表、以生产Preferences/BLE行为为基准的真机或datasheet依据、收敛为共享桩头后探针编译矩阵（sketch探针 vs 头文件探针）是否可共存。",
    "counterevidence": "两套桩均直接编译生产头文件/完整sketch且Python持有期望（f_hostunit decisions），漂移局部于替身语义而非复刻逻辑；短期保留双_harness可能各自适配探针入口，强制合并反而可能扩大改动面，收敛收益须以差异实际咬合新用例为条件。"
  },
  {
    "id": "q_evolution_04",
    "question": "文档漂移的机械门禁由谁维护、覆盖到哪一层？handoff时效仅验祖先关系（f_hostunit_09）、历史链接已失效125+108+211处（f_docscurrent_02、f_docstasks_e_01/06），需裁决在test_cmd/contract套件中增加链接存在性与handoff新鲜度校验的归属，并确认历史task只加superseded注记不回写正文的政策，避免门禁误伤历史存档。",
    "units": [
      "docs_current_root",
      "docs_tasks_early",
      "docs_tasks_late",
      "host_unit_tests_probes"
    ],
    "evidence_needed": "现行门禁清单（md_format/pre-commit/contract套件）对链接与时效的实际覆盖、失效链接中现行引用与纯历史存档的比例、新增校验的豁免名单口径（历史目录 vs 现行blueprint/README）。",
    "counterevidence": "核心契约文档（HID三路径、无手势、加密快照）经核对基本准确，漂移主要在入口与历史引用层；对550个历史task文件做全量链接门禁可能成本高于收益，若现行文档已由task收尾流程的follow-up链衔接，新增门禁的边际价值需以现行层失效计数为条件。"
  }
]
```

## question_decisions

```json
{
  "q_evolution_01": {
    "result": "needs_user",
    "reason": "精查确认机制层无争议：HID_TOKEN无NVS存储、无运行时轮换/双口令/epoch，核心耦合3处（设备镜像、APK内置资产、手机加密配置）加构建源头secrets.h为必改第4点，host Wi-Fi调试客户端的local.properties/env为条件第5点，unpair仅清owner/bonds不换口令。分发接收方（缺口A）、token共享范围（缺口B，单对唯一值与同secrets.h/firmware.bin批次/全局共享仓内不可区分）、单设备撤销粒度与Wi-Fi debug出机面（缺口C）仓内无per-device provisioning、无release渠道或接收方记录，不可裁定须用户明示。对f_global_evolution_02定级影响：保持Medium不降级，明示前按秘密件管理APK内置镜像，不以假设个人侧载降级f_hoste2e_09/f_firmware_01/03/f_appbuild_05；对外分发、共享或要求单体撤销任一成立则触发epoch/双口令改造并上调评级。",
    "followup_sha256": "6836d2afac083c2bd174ae1cf263d19b408fe61faf01b0570f5c83c94fe23274"
  },
  "q_evolution_02": {
    "result": "confirmed",
    "reason": "唯一持久通道成立（限模板缺陷代码修复）：.repo_template整树硬同步覆盖非PROTECT条目、AGENTS明文仅模板演进时修改且不自改不绕过、t0029/t0090实证上游修复61b6c11随同步9f56cc1进入且本仓零增量、apply单FileTransaction+干净树preflight+expected-commit+contract测试+失败全回滚为唯一写入口；PROTECT_NAMES仅保sync_manifest/sync_policy元数据，omni-bot-api同步删除后手工恢复非持久豁免。时效子项insufficient如何作为限制保留：仓内无SLA、无issue→fix时长台账（报告稿只留.scratch不commit），仅2026-12-02 t0029单日anecdote与六次同步节奏，不足以证明可保证时效，故时效不随主结论confirmed升级，保留为未决限制——不得据通道成立推定f_taskops_01等High缺陷可及时收敛；临时处置边界亦无正面明文（仅禁令+上报停发+失败停跑），本地临时补丁的准入/标记/期限/回滚义务未定义，须另行落字或继续禁止。",
    "followup_sha256": "691e0ffa08377dd96ee8a554d20da5a0d38cfb8a329fdbe1534328c0e4a61368"
  },
  "q_evolution_03": {
    "result": "confirmed",
    "reason": "23项逐API差异中12项咬合现有探针断言、11项未咬合且不阻断裁定；逐子系统权威为超集合并而非任一套整套胜出：以firmware_stubs为基底取onWrite路由+权限门控、USB报告日志、WiFi timed-close与输出记录、回调空安全、经典键码、Preferences纯ns:key存储模型，以hid_session为基底取BLE notify解码计数/故障注入、status 2arg捕获、reportMap/feature/getMTU记录、voice全家、on_delay钩子，共同偏离项以生产头为准重定义。收敛时机=独立分阶段清理task（阶段1 additive共享超集头保留双驱动API、阶段2 Preferences纯存储并改写session约35处phone静态播种后删旧套），不顺带下次固件改动捆绑、不无限期保留双套；C++17多TU与C++20单TU矩阵可由header-only inline变量共享头共存。",
    "followup_sha256": "9cf592caa0630fa029161c2b09e93f32954bdd70d58e79375717ccadbd5ffda7"
  },
  "q_evolution_04": {
    "result": "confirmed",
    "reason": "门禁归属与覆盖层可裁定：新增链接存在性与handoff新鲜度门禁归消费仓tests/unit/test_docs_consistency.py（经testing.md test_cmd的pytest tests/unit运行），不进模板pre-commit/md_format/contract套件（后者仅模板仓维护且只管格式与工具链契约）；覆盖仅现行层（README/AGENTS非模板区/handoff/blueprint/specs/guides/findings相对链接，抽样20文件9条0失效，architecture.md:50正文手写路径1处失效须第二阶段同层扩展），历史层docs/tasks/**与docs/reviews/review_*/**合计444项（125+108+211单位不一、占比>99.7%）明确排除、只加superseded/迁移注记不回写正文。历史不回写政策无统一明文须落字：实施时把排除清单与只加注记不回写写进testing.md verification_notes与测试docstring；handoff新鲜度以祖先成立且head_commit→当前ref距离≤小阈值（不得严格相等，自引用悖论），ref缺失时跳过距离项只验格式。",
    "followup_sha256": "272c2fc11eca7e25c56967f67e25d7123b29edcc2302aadc6dcef4687945ba14"
  }
}
```
