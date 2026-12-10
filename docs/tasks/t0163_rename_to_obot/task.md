# Task spec

## 背景

- 来源：用户口述「改名 obot」，并确认范围：目录名、软件名、工程名、GitHub 仓库名、所有地方全改，不再出现旧名。
- 内容：把项目品牌与工程标识从「欧宝 / omni_bot」全量更名为 `obot`，覆盖本地目录 `~/kar/code/omni_bot`、应用显示名与全部界面/无障碍/提示词文案、Gradle 工程名 `rootProject.name`、GitHub 仓库 `TuTouPower/omni_bot` 及 remote、开放 API 技能名 `omni-bot-api` 与命令、环境变量与配置键（`OMNI_RELEASE_*`、`OMNI_BOT_API_TOKEN`、`omni.release.*`、`omni.screenshot.dir`）、偏好名（`omni_ui_prefs`）、测试类名与期望文案及现行文档（README、AGENTS、blueprint、specs、guides、handoff）。现行层盘点（排除 `.git`、`docs/reviews/`、`docs/tasks/` 历史与 `.repo_template/`）：含 `omni`（不分大小写）18 个文件、含「欧宝」40 个文件。
- 待定与例外（晋升 todo 前须定）：`applicationId` 现为 `com.aiou.agent`／`com.aiou.testapp`，本身不含旧名；是否改 `obot` 系包名须用户给出具体新包名，改则视为新 App、加密快照不自动迁移，须先定备份恢复路径；第三方标识 `sherpa-onnx-omnilingual-*` 与 `OfflineOmnilingualAsrCtcModelConfig` 非本项目旧名，机械替换会断模型路径，应保留；`omni-bot-api` 技能源在模板硬同步树内，就地改名会被下次模板同步覆盖，须先定持久通道；历史层 `docs/tasks/` 与 `docs/reviews/` 是否回写、现存 worktree 目录名（如 `omni_bot_t0143`）如何迁移，须一并定口径后把每类落成 AC。
