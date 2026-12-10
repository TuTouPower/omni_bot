# Task spec

## 背景

- 来源：用户口述「改名 obot」并两度确认扩围：目录名、软件名、工程名、GitHub 仓库名、包名、第三方标识与 Skill 全改；不再出现 `omni` 单词；中文名「欧宝」保留不变。
- 内容：把全部英文工程标识从旧名全量更名为 `obot`，覆盖本地目录 `~/kar/code/omni_bot`、Gradle 工程名 `rootProject.name`、GitHub 仓库 `TuTouPower/omni_bot` 及 remote、环境变量与配置键（`OMNI_RELEASE_*`、`OMNI_BOT_API_TOKEN`、`omni.release.*`、`omni.screenshot.dir`）、偏好名（`omni_ui_prefs`）、测试类名（如 `OmniVisualAndEndToEndTest`）、布局 id（如 `omniNavbar`）及现行文档（README、AGENTS、blueprint、specs、guides、handoff）。中文显示名「欧宝」与含「欧宝」的界面、无障碍、提示词及测试文案保留不变，只处理其中的英文旧名。
- 包名与 Skill：主 App 包名 `com.aiou.agent` 改为用户定名 `com.obot.app`，测试 App 同步改为 `com.obot.testapp`；覆盖 Kotlin `package`/`import`、`namespace`、`applicationId`、Manifest 组件名、广播 action、DEV_TEST 包名围栏与全部包名引用，旧根 `aiou` 连带标识（`_aiou._tcp` mDNS、`aiou://` 深链、`AiOu*` 类名与文件名）一并改 `obot`。开放 API Skill `omni-bot-api` 改为 `obot-api`，含 `.repo_template/skills/` 源目录、`.agents/skills/` 软链、`.opencode/commands/` 命令、`registry.json` 条目与契约测试硬编码路径；`t0146` 规划的用户分发包 `assets/user_skill/omni-bot/` 与缓存目录 `~/.omni-bot/` 引用一并改名。
- 第三方标识：`OfflineRecognizer.kt` 中的 `OfflineOmnilingualAsrCtcModelConfig`、`omnilingual` 字段与 `sherpa-onnx-omnilingual-*` 模型目录字符串全部改名（实际离线 ASR 用 Paraformer 平铺资产，`fetch_asr_models.py` 不引用该目录，改名须验证无调用方与原生层依赖）。验收口径：现行工作树全文件不分大小写搜索 `omni` 零命中。
- 待定（晋升 todo 前须定）：改包名后视为新 App，加密快照不随覆盖安装迁移，执行前须在真机导出加密备份并验证恢复，严禁卸载旧包丢数据；Skill 源在模板硬同步树内，就地改名会被下次模板同步覆盖，须先定持久通道；`docs/research/` 中外部同名项目专名、历史层 `docs/tasks/` 与 `docs/reviews/` 记录、现存 worktree 目录名（如 `omni_bot_t0143`）及 `.git` 历史的改写口径须定后落 AC。
