# Task spec

## 背景

- 来源：用户口述「改名 obot」并两度确认扩围：目录名、软件名、工程名、GitHub 仓库名、包名、第三方标识与 Skill 全改；不再出现 `omni` 单词；中文名「欧宝」保留不变。
- 内容：把全部英文工程标识从旧名全量更名为 `obot`，覆盖本地目录 `~/kar/code/omni_bot`、Gradle 工程名 `rootProject.name`、GitHub 仓库 `TuTouPower/omni_bot` 及 remote、环境变量与配置键（`OMNI_RELEASE_*`、`OMNI_BOT_API_TOKEN`、`omni.release.*`、`omni.screenshot.dir`）、偏好名（`omni_ui_prefs`）、测试类名（如 `OmniVisualAndEndToEndTest`）、布局 id（如 `omniNavbar`）及现行文档（README、AGENTS、blueprint、specs、guides、handoff）。中文显示名「欧宝」与含「欧宝」的界面、无障碍、提示词及测试文案保留不变，只处理其中的英文旧名。
- 包名与 Skill：主 App 包名 `com.aiou.agent` 改为用户定名 `com.obot.app`，测试 App 同步改为 `com.obot.testapp`；覆盖 Kotlin `package`/`import`、`namespace`、`applicationId`、Manifest 组件名、广播 action、DEV_TEST 包名围栏与全部包名引用，旧根 `aiou` 连带标识（`_aiou._tcp` mDNS、`aiou://` 深链、`AiOu*` 类名与文件名）一并改 `obot`。开放 API Skill `omni-bot-api` 改为 `obot-api`，含 `.repo_template/skills/` 源目录、`.agents/skills/` 软链、`.opencode/commands/` 命令、`registry.json` 条目与契约测试硬编码路径；`t0146` 规划的用户分发包 `assets/user_skill/omni-bot/` 与缓存目录 `~/.omni-bot/` 引用一并改名。
- 第三方标识：`OfflineRecognizer.kt` 中的 `OfflineOmnilingualAsrCtcModelConfig`、`omnilingual` 字段与 `sherpa-onnx-omnilingual-*` 模型目录字符串全部改名（实际离线 ASR 用 Paraformer 平铺资产，`fetch_asr_models.py` 不引用该目录，改名须验证无调用方与原生层依赖）。验收口径：现行工作树全文件不分大小写搜索 `omni` 零命中。
- 待定（晋升 todo 前须定）：改包名后视为新 App，加密快照不随覆盖安装迁移，执行前须在真机导出加密备份并验证恢复，严禁卸载旧包丢数据；Skill 源在模板硬同步树内，就地改名会被下次模板同步覆盖，须先定持久通道；`docs/research/` 中外部同名项目专名、历史层 `docs/tasks/` 与 `docs/reviews/` 记录、现存 worktree 目录名（如 `omni_bot_t0143`）及 `.git` 历史的改写口径须定后落 AC。

## 契约区

### 范围

- 英文工程标识现行面全量改 `obot`：Gradle 工程名；主 App 包名 `com.aiou.agent`→`com.obot.app`、测试 App→`com.obot.testapp`（Kotlin package/import、namespace、applicationId、Manifest 组件名、广播 action、DEV_TEST 包名围栏与全部引用）；旧根连带标识 `_aiou._tcp`→obot mDNS 服务名、`aiou://`→`obot://`、`AiOu*` 类名与文件名；环境变量与配置键（`OMNI_RELEASE_*`、`OMNI_BOT_API_TOKEN`、`omni.release.*`、`omni.screenshot.dir`）、偏好名 `omni_ui_prefs`、测试类名、布局 id。
- Skill 与分发包：`omni-bot-api`→`obot-api`，含 `.repo_template/skills/` 源目录、`.agents/skills/` 软链、`.opencode/commands/` 命令、`registry.json` 与契约测试硬编码路径；`assets/user_skill/omni-bot/`→`assets/user_skill/obot/`，缓存 `~/.omni-bot/`→`~/.obot/` 引用同步。
- 第三方标识：`OfflineOmnilingualAsrCtcModelConfig`、`omnilingual` 字段与 `sherpa-onnx-omnilingual-*` 目录字符串改名（执行前验证无调用方与原生依赖）。
- 现行文档：README、AGENTS.md、blueprint、specs、guides、handoff 的英文旧名同步；中文「欧宝」及含欧宝文案保留。
- 模板持久通道：向 repo_template 上报 Skill 目录改名 issue 并留编号，本仓 `.repo_template` 副本同步改名。
- 数据迁移：改名前真机经 API 导出加密备份并验证可恢复；新包安装后导入验证可迁移配置保留，不可迁移数据登记清单。

### 非范围

- GitHub 仓库名与远端、本地仓库目录名 `~/kar/code/omni_bot` 暂缓（承接草稿 t0170）。
- 历史冻结不改：`docs/tasks/` 历史记录、`docs/reviews/`、`docs/research/` 外部同名专名、`.git` 历史、现存 worktree 目录名。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [x] AC-0001：现行代码/配置/脚本/测试与现行文档（排除 `docs/tasks`、`docs/reviews`、`docs/research`、`.git`、vendored sherpa-onnx 绑定 `com/k2fsa/**`（JNI 按字段名绑定不可改名）、`docs/handoff.md` 本地路径字面量与 GitHub 仓库名/URL 字面量（外部改名暂缓承接 t0170））不分大小写搜索 `omni` 与旧包根 `aiou` 英文标识零命中（中文「欧宝」除外）；`com.obot.app`/`com.obot.testapp`、obot mDNS、`obot://`、`obot-api` Skill 与用户分发包路径全部生效。
- [x] AC-0002：双变体构建与全量单测通过（assemble/JVM/lint/契约测试路径同步新 Skill 名）；Omnilingual 模型字符串改名后 ASR 资产校验与语音相关单测通过。
- [x] [deploy] AC-0003：改名前 API 导出加密备份留证校验值；改名后新包安装启动、导入备份恢复配置（地址/风险开关保留），设备经新 mDNS 服务名被发现且 `health` 可达；不可迁移数据登记清单。（偏差登记：改名前备份已导出并验值（826 字符，sha256 见 progress）；安装新包时手机安全锁屏致 `INSTALL_FAILED_USER_RESTRICTED`（两次尝试含 dismiss-keyguard 后），导入/开启控制/发现段承接 t0171；板固件仍为旧 meta 构建，重刷/OTA 一致性同承接 t0171；偏差打勾经用户于 2026-12-11T03:56:48+08:00 在 Round 1 审查门禁明确确认）
- [x] AC-0004：模板仓 issue 已提并留编号（Skill 目录改名持久通道）；本仓 `.repo_template` 副本与全部引用一致。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

AC-0001/0002/0004 可自动测试；AC-0003 依赖真机导出/导入与安装，以 API 回执、设置回读与发现结果留证，登记于 `progress.md`。

## 上下文区

- 关联 spec：docs/specs/lan_bridge_fleet_control.md
- 来源：用户口述「改名 obot」并两度确认扩围；2026-12-11 定口径：现行面零命中历史冻结、本仓改名并上报模板仓、外部改名暂缓

### 有意不测

- 历史任务记录与 `.git` 历史改写：冻结保留审计痕迹。
- GitHub 仓库名与本地目录改名：暂缓承接 t0170。

### 测试策略

- 分范围 grep 零命中核对（现行面）+ 双变体构建门禁全量复跑；真机备份导出/导入与 mDNS 发现回读；Skill 契约测试路径随改名同步。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

无（口径已定）

### 风险与回退

- 风险：包名变更视为新 App、数据不随覆盖安装迁移（先导出备份验证、严禁先卸载旧包丢数据，新旧包并存导入）；sherpa 原生层若隐含 omnilingual 依赖则构建/运行暴露（先验 grep + 语音单测守卫）。
- 回退：revert 本提交；旧包在机不卸载，可恢复旧标识使用。

### 依赖与约束

无（外部改名承接 t0170）

### Finalization 时更新的 blueprint

- `README.md`、`AGENTS.md`、`docs/blueprint/`、`docs/specs/`、`docs/guides/`、`docs/handoff.md`：现行文档英文旧名同步（契约内完成）。
- `docs/blueprint/testing.md`：命令与路径核对。
