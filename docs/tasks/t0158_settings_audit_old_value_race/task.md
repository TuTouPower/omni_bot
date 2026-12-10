# Task spec

## 背景

- 现象：开放 API 并发 PATCH 或本机 UI 修改 `pointer_policy`/`theme_mode` 时，设置变更审计行（`appendSettingChange`）可能记录过时旧值；指针/主题偏好保存失败提前返回时，已提交配置字段的变更亦无专用审计行，仅剩 HTTP 层通用行。
- 影响：仅审计日志旧值精度。配置落盘值本身正确，不影响设置生效与回读。
- 根因：`open_api_controller.kt` 的 `patchSettings` 在 `runtime.updateConfig` 存储事务前读取 `previousPointer`/`previousTheme`（:556），保存与审计共用该快照（:633、:651），未与本机 UI 保存路径共享同一临界区；保存失败在审计循环前返回（:634、:639）。已确认同类位点仅此一处：其余配置字段旧值已在存储锁内捕获（:564），`api_port`/`api_enabled` 监听动作已归属发起响应收尾。
- 测试缺口：现有用例按单请求串行回读审计，不覆盖双字段并发 PATCH 与本机 UI 并发写。应补存储层锁内读-改-写返回真实旧值的并发用例，并覆盖保存失败时已提交配置仍补写审计行。
- 线索：t0147 Round 2 代码审查 finding `t0147_code_f0014`（minor），residual of `t0147_code_f0007`；顺带收敛 `patchSettings` 复杂度。
