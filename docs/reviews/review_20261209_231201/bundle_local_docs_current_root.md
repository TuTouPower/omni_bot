# bundle_local_docs_current_root

## responsibilities

- README.md 为产品入口与现行运行说明，AGENTS.md 为 agent 行为与目录写权规则，docs/blueprint 为架构/领域/约定/测试门禁与决策的现行长期真相
- docs/specs/standalone_voice_assistant.md 为长期产品规格，docs/guides/open_api.md 为人类操作指南，docs/findings 为已验证技术发现，docs/handoff.md 为当前交接快照
- docs/research 为带日期的外部调研（未来提案须与现行实现分开），docs/spikes/s0001 为已 completed 的 spike 报告，docs/reviews/review_20261203 为既往全仓审阅及整改销账台账
- .gitignore/.md_kx.toml/.prettierignore/.worktreeinclude 为根配置；.opencode/commands 为 repo_sync 从 .repo_template/skills 生成的命令，明示 Do not edit directly，符合改源不改生成产物

## interfaces

- README 与 guides 指向 .agents/skills/omni-bot-api/SKILL.md 作为开放 API 全量端点契约权威；该符号链接在工作区可解析，源文件位于 .repo_template/skills/omni-bot-api/SKILL.md
- blueprint/testing.md 的 doctor_cmd/test_cmd/blackbox_verify 为机械门禁锚点，并引用 scripts/firmware_flash.py 的 backup/verify-backup/rollback 流程
- README 引用的 usb_device_filter.xml、src/firmware/hid_bridge/README.md、scripts/firmware_flash.py、src/firmware/build.sh、tests/e2e/run_regression.py 与 test_testapp.py 均存在

## dependencies

- 模板工具链 .repo_template 同步生成 .opencode/commands 与 AGENTS.md 模板区；模板区外项目规则与模板区内规则须分开维护
- 构建依赖 JDK 17、Android SDK 35（与 build.gradle.kts 的 compileSdk 35/minSdk 30/JVM 17 一致）、arduino-cli esp32:esp32@4.0.0、本地拉取的 sherpa-onnx 资产（位于被忽略目录）
- 文档一致性测试 tests/unit/test_docs_consistency.py 属其他审阅单元，本单元仅作上下文阅读：共 4 个测试，其中 handoff 测试只校验 branch 可解析且 head_commit 是该分支祖先，不校验时效新鲜度

## flows

- 规格流程：spec 定义长期目标，task/worktree 实施，收尾后 blueprint/search/findings/handoff 按权属更新；findings 由 spike 或日常验证写入并跨 task 复用
- 恢复流程：README 端侧备份与恢复、testing.md 固件烧录前 backup+verify-backup 与 rollback、handoff 禁止卸载命令，均包含前置或恢复条件
- 状态流：handoff 应随主干 HEAD 更新 branch 与 head_commit，并区分已交付与待真机补验项

## constraints

- 现行红线：不申请无障碍手势、触控经 ESP32 HID 执行、不注册实体键盘、不擅改用户默认输入法等个人设置、ADB 文本逐词注入并回读
- 开放 API 默认关闭、风险拦截默认开启、DEV_TEST 围栏独立于风险开关；同一时刻仅允许 1 个任务或原子操作，冲突 409
- 密钥与本地数据不入 Git：.env 系列、keystore/local.properties、精确路径的 firmware secrets.h、/local/\*、artifacts/data/.scratch 及模型/固件资产目录已被忽略
- blueprint/architecture.md 与 domain.md 在 AGENTS 中被标注为模板占位符、填充前不视为权威；经核查两者现已是本项目实质内容，conventions.md/testing.md 亦已按本仓技术栈填充，未发现空壳冒充权威

## decisions

- docs/blueprint/decisions/20261209_open_api_listen_surface.md：保持绑定 0.0.0.0、推荐地址只选 Wi-Fi 类接口、无 Token 仅 401、明文残余风险靠受控网络与轮换缓解、不做接口收窄/子网白名单/内置 TLS
- architecture/domain/spec 一致记录统一三路径 HID（usb_abs/ble_abs/ble_rel）、双外设形态、端侧离线 ASR/TTS 与多视觉模型强制多模态准入

## evidence

- 静态链接扫描本单元全部 Markdown 相对链接共 241 条：125 条死链全部位于既往 review 文件，其余文件死链为 0（行号锚点另计，GitHub #L 形式不计失效）
- 敏感信息扫描（仅类型与位置，不复制原文）：docs/handoff.md:16 私有局域网 IP 型与占位凭据字面值型、docs/handoff.md:20 绝对家目录路径型、docs/findings/d0008:11 完整 BLE MAC 型、AGENTS.md:18 家目录相对内部路径型；README/guides 中的 token 均为占位符类型
- 一致性抽查通过：USB VID 十进制值与 usb_device_filter.xml 一致、SDK 35/JDK 17 与 Gradle 一致、开放 API 默认端口 8765 与 32 字节 Token 与实现常量一致、实现默认绑定地址与决策文件一致
- git 时效证据：当前 HEAD 为 252750f，handoff 记录的 head_commit ceb1a3f 落在其后已有 t0128 提交与 t0130/t0135/t0138-t0140 合入及 t0142 修复（以 git log 只读核查）
- test_docs_consistency.py 上下文证据：handoff 新鲜度仅以祖先关系判断，无法检出 head_commit 已落后当前主干数十个提交的情形

## uncertainties

- README 中接麦后声学唤醒待补验，与 handoff 中外设麦克风离线识别已完成、testing 中接麦真机流程的表述边界无法仅凭本单元文档判定：前者可能指声学唤醒触发率，后者可能指按键/控制触发后的录音转写，t0095 任务在其他单元
- research 中外部项目的量化数字（如压缩比、成功率下降）文件第八节已标为自报/未在本项目复现，本单元未联网复核原文
- GitHub 远端当前可见性未联网确认；因仓库含 MIT LICENSE 且远端为 GitHub https 地址，敏感标识按开源暴露口径评估
- firmware_flash.py 的 backup/verify/rollback 实现本身属其他单元，本单元仅核查文档是否写明前置、停止、恢复与验证条件
- tests 视角为静态阅读 test_docs_consistency.py（其他单元）而非执行：其 4 个测试是否在当前环境通过，未在本只读单元运行验证
- 既往 review 的处置结论（如已修复提交号）未逐一回溯重验，本单元仅核查其链接与时态呈现

## Findings

- [Medium][95] docs/handoff.md:9 — 交接快照 head_commit 与焦点落后当前主干，仍自称当前有效上下文

    - ID: f_docscurrent_01; verification: static
    - Evidence: docs/handoff.md:5-9 声明只维护当前上下文并记录 head_commit ceb1a3f 开头的固定提交; 只读 git log 显示当前 HEAD 252750f，其后含 t0128 实现提交 98be847 与 t0130/t0135/t0138-t0140 合入、t0142 修复; docs/handoff.md:7,17 仍称 t0128 尚未提交评审、完成提交前不得视为交付，而 t0128 progress 已为 done 且已有实现提交; 上下文测试 tests/unit/test_docs_consistency.py:57-67 只断言该提交存在且为分支祖先，落后数十个提交仍可通过
    - Impact: 接手人会以过期焦点与过期 head_commit 恢复工作，可能重复已交付任务或在错误基线上决策
    - Fix: 更新 handoff 的时间戳、branch、head_commit 与已完成/未完成清单至当前主干，并把新鲜度校验升级为 head_commit 与当前 HEAD 的距离或一致性断言

- [Medium][95] docs/reviews/review_20261203_development_rules/review_development_rules.md:11 — 既往 review 台账 125 条相对链接已失效且以当前树相对路径书写

    - ID: f_docscurrent_02; verification: static
    - Evidence: 静态扫描 241 条相对链接中 125 条死链全部位于该文件，如第 11 行起指向已重命名包名路径与已移除的 Mac 编排脚本; 该文件第 3 行虽有审阅基线提交号，但正文以当前树相对链接（../../../src/...）引用代码，且逐项内嵌已修复处置，呈现为持续更新的台账而非冻结快照; 其余本单元 Markdown 文件死链数为 0
    - Impact: 历史证据不可追溯，读者点开链接落空后可能误判处置结论，且同类问题在其他历史台账会继续累积
    - Fix: 将该文件明确定为冻结历史快照并加横幅，或把代码链接改到基线提交的固定 permalink；台账后续处置改记于新文件或任务回执，不再就地叠补丁式处置

- [Medium][90] README.md:31 — README 与指南把开放 API 暴露面写成局域网/VPN，弱于 0.0.0.0 全接口绑定决策

    - ID: f_docscurrent_03; verification: static
    - Evidence: README.md:31 与 docs/guides/open_api.md:3 称供局域网、VPN 或自备穿透网络中的 Agent 使用，未提其他接口类型; docs/blueprint/decisions/20261209_open_api_listen_surface.md:5,15-16 明确默认绑定 0.0.0.0 且蜂窝、USB/蓝牙共享、热点客户端同属可达面，主要残余风险为明文流量旁路窃取 Token; 上下文核查实现默认绑定地址为 0.0.0.0，与决策文件一致，与 README/指南的入口表述不一致
    - Impact: 用户可能在非受控网络（蜂窝数据面、手机热点客户端、USB/蓝牙共享）开启 API 时误以为仅局域网/VPN 可达，低估明文 Bearer Token 暴露面
    - Fix: README 第 29-33 行与 guides 第 3 行同步决策口径：写明开启后监听设备全部网络接口、仅应在受控网络/VPN/加密穿透内使用，并链接该决策文件

- [Medium][85] docs/specs/standalone_voice_assistant.md:18 — 长期规格唤醒词示例仍为品牌词且第一节停在带麦单板形态

    - ID: f_docscurrent_04; verification: static
    - Evidence: 第 18 行举例的多个唤醒词中含与现行固件无关的品牌词（如乐鑫、小爱、Jarvis 类示例），第 16 行单板形态只写连接数字麦克风; README.md:96 与 docs/blueprint/architecture.md:39 记录现行镜像为 13 套无品牌名唤醒词、默认词为嗨小欧一类自有命名，并含无麦纯裸板用手机麦形态; 规格 tasks 清单含已 done 的双外设形态任务 t0127，但规格正文未描述无麦形态的手机麦收音路由
    - Impact: 以 spec 为长期权威的读者会误判已烧录词表与硬件形态，进而提出与现行固件/README 冲突的验收或采购要求
    - Fix: 更新规格第一节：删除品牌示例词，改为现行 13 套无品牌词清单口径，并补带麦/无麦双形态与无麦时手机短时开麦的规格段落

- [Medium][90] docs/handoff.md:16 — 现行文档与发现记录含内部网络、家目录路径与完整设备标识符

    - ID: f_docscurrent_05; verification: static
    - Evidence: docs/handoff.md:16 含私有局域网 IP 型地址与占位凭据字面值型内容（原文不复制）; docs/handoff.md:20 含绝对家目录路径型字符串，指向本机签名材料所在位置（原文不复制）; docs/findings/d0008:11 含完整 BLE MAC 型设备标识符；同文件 d0002:12 已采用部分掩码写法，可见该仓已有掩码惯例; AGENTS.md:18 含家目录相对的本地调研仓库路径型字符串
    - Impact: 仓库远端为 GitHub 且含 MIT LICENSE，上述标识随开源暴露家庭局域网拓扑、本机目录结构与外设硬件标识，可被用于设备追踪或针对性连接尝试；且已入 Git 历史，改当前文件不消除历史副本
    - Fix: 现行文件分别改为泛化占位（如 \<LAN_IP>、相对路径表述、MAC 前段掩码），并评估对 Git 历史的处置（至少在 issue 中记录暴露范围与是否需要改写历史由用户拍板）

- [Low][92] docs/blueprint/testing.md:46 — test_cmd 硬编码本机工具链绝对路径，与 doctor_cmd 的环境变量检查不一致

    - ID: f_docscurrent_06; verification: static
    - Evidence: 第 28-29 行 doctor_cmd 要求 JAVA_HOME/ANDROID_HOME 环境变量已设置且可用; 第 46 行 test_cmd 却把 JAVA_HOME/ANDROID_HOME 覆写为本机 Homebrew 绝对路径常量（路径类型为本机安装前缀，不复制原文）; README.md:39-45 只写明 JDK 17 与 SDK 35，未规定该安装前缀
    - Impact: 在其他机器或 CI 上 doctor 通过而 test_cmd 因路径不存在或版本不对失败，门禁可移植性与自检结论互相矛盾
    - Fix: test_cmd 改为直接使用 doctor_cmd 已校验的 JAVA_HOME/ANDROID_HOME，仅在注释中给出 Homebrew 安装示例

- [Low][75] README.md:29 — 开放 API 与风险拦截契约在多处全文重复定义，违反单一权威规则并已出现口径漂移

    - ID: f_docscurrent_07; verification: static
    - Evidence: 同一契约在 README.md:29-35、docs/guides/open_api.md:15-19、docs/specs:58-63、docs/blueprint/architecture.md:54,67 与 decisions 文件中各自完整复述鉴权、409 互斥、两类停手与关闭后放行清单; guides 第 23 行已声明 SKILL.md 含全部端点与处理规则，但其余文件仍全文复述而非摘要加链接; 暴露面表述已在决策与入口文档间漂移（见 f_docscurrent_03），显示多源复述的同步成本
    - Impact: 任一处改契约时其余复述点容易漏改，长期规格、架构与用户指南会各自给出过期行为，读者无法确定哪一份为权威
    - Fix: 指定 SKILL.md 为端点契约权威、决策文件为监听面权威、spec 为产品行为权威，其余位置只保留摘要与相对链接

- [Low][80] docs/blueprint/architecture.md:50 — 架构章节一处路径不存在且两条 findings 证据停留在改名前标识符

    - ID: f_docscurrent_08; verification: static
    - Evidence: 第 50 行所写 src/app/agent 路径在工作区不存在，实现位于 src/app/src/main/java/com/aiou/agent 路径下; docs/findings/d0004:12 与 d0005:12 的证据仍使用改名前的旧服务/旧包标识符（类型为历史标识符，不复制原文），但两条目均标注现状有效且未注明改名映射; 其余本单元相对文件链接死链为 0，属正文手写路径而非 Markdown 链接漏检
    - Impact: 按图索骥的检索与代码定位失败，findings 的历史证据无法与现行源码直接对应，削弱其作为跨 task 复用依据的可核查性
    - Fix: 修正第 50 行路径为现行源码根路径，并在 d0004/d0005 证据后注明历史标识符与现行对应的改名映射

- [Low][75] .gitignore:17 — .gitignore 只忽略单一路径的 secrets.h，未覆盖约定文字所指的其他位置副本

    - ID: f_docscurrent_09; verification: static
    - Evidence: .gitignore:17 仅忽略 src/firmware/hid_bridge/secrets.h 一条精确路径; docs/blueprint/conventions.md:32 以无路径限定方式要求不提交 secrets.h; 只读 git check-ignore 核查：仓库根或 src 下的同名文件均未被忽略；项目已知位置 .env 系列、keystore、local.properties 与 /local/ 目录均已被覆盖
    - Impact: 开发者若把含真实令牌的固件凭据头误放到其他目录，该文件可被直接提交而无忽略门禁提示
    - Fix: 将忽略规则扩展为覆盖任意位置的该文件名（保留 secrets.example.h 例外即可），并确认已跟踪的测试替身文件不受影响

## views

```json
{
  "security": {
    "status": "completed",
    "reviewer": "subagent_local_docs_current"
  },
  "correctness": {
    "status": "completed",
    "reviewer": "subagent_local_docs_current"
  },
  "contracts": {
    "status": "completed",
    "reviewer": "subagent_local_docs_current"
  },
  "performance": {
    "status": "not_applicable",
    "reviewer": "subagent_local_docs_current",
    "reason": "纯文档与根配置单元无运行时代码、查询或 IO，性能视角不适用；文档规模与重复定义在 design/documentation 视角评估"
  },
  "design": {
    "status": "completed",
    "reviewer": "subagent_local_docs_current"
  },
  "robustness": {
    "status": "completed",
    "reviewer": "subagent_local_docs_current"
  },
  "tests": {
    "status": "completed",
    "reviewer": "subagent_local_docs_current"
  },
  "documentation": {
    "status": "completed",
    "reviewer": "subagent_local_docs_current"
  }
}
```

## files_reviewed

```json
[
  ".gitignore",
  ".md_kx.toml",
  ".opencode/commands/omni-bot-api.md",
  ".opencode/commands/repo-cleanup.md",
  ".opencode/commands/repo-template-sync.md",
  ".opencode/commands/task-auto-run.md",
  ".opencode/commands/task-draft-create.md",
  ".opencode/commands/task-draft-run.md",
  ".opencode/commands/task-integrate.md",
  ".opencode/commands/task-preflight.md",
  ".opencode/commands/task-todo-create.md",
  ".opencode/commands/task-todo-run.md",
  ".opencode/commands/template-issue-report.md",
  ".prettierignore",
  ".worktreeinclude",
  "AGENTS.md",
  "LICENSE",
  "README.md",
  "docs/blueprint/architecture.md",
  "docs/blueprint/conventions.md",
  "docs/blueprint/decisions/20261209_open_api_listen_surface.md",
  "docs/blueprint/domain.md",
  "docs/blueprint/testing.md",
  "docs/findings/d0001_esp_sr_wakenet9_clean_oob_crash.md",
  "docs/findings/d0002_meizu_ble_mouse_consumer_ime.md",
  "docs/findings/d0003_meizu_ble_mt_touch_and_rel_mouse_coexist.md",
  "docs/findings/d0004_meizu_floating_paste_menu_a11y_window.md",
  "docs/findings/d0005_meizu_a11y_screenshot_cooldown_interval.md",
  "docs/findings/d0006_meizu_offline_tts_tail_guard.md",
  "docs/findings/d0007_meizu_usb_abs_mouse_rotary_encoder.md",
  "docs/findings/d0008_meizu_ble_hogp_gatt_smp_stagger.md",
  "docs/findings/d0009_meizu_adb_text_injection_ime.md",
  "docs/findings/d0010_sherpa_onnx_android_assets.md",
  "docs/guides/open_api.md",
  "docs/handoff.md",
  "docs/research/ai_phone_agent_harness.md",
  "docs/reviews/review_20261203_development_rules/review_development_rules.md",
  "docs/specs/standalone_voice_assistant.md",
  "docs/spikes/s0001_ble_hogp_reconnect_coexistence/report.md"
]
```
