# Task spec

## 背景

- 来源：t0163 改名口径（用户 2026-12-11 定：外部改名暂缓）
- 内容：t0163 仓内标识改名后承接的外部改名人工步骤：(1) GitHub 仓库 `TuTouPower/omni_bot` 改名为 `obot` 并更新本地 `origin` remote（GitHub 自动重定向旧链接，合并/克隆地址回归后核对）；(2) 本地目录 `~/kar/code/omni_bot` 改名为 `~/kar/code/obot`，同步更新各 worktree 注册路径、终端与编辑器打开路径（改名前先拆除/重登记现存 worktree，避免路径失效）；(3) 对外文档中的仓库链接与徽章地址回归核对。执行前先确认无进行中 task/会话占用旧路径，失败可改回目录名与 remote 恢复。
