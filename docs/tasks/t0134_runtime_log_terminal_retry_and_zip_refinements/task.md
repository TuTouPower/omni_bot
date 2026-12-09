# Task spec

## 背景

- 来源：`t0122` 遗留 minor：`t0122_code_f0002`~`f0007`、`t0122_test_f0004`~`f0008`。
- 内容：
    1. 正常 `finished`/`partial`/`ask_user`/`max_*` 终态当前也写入 `blocked/terminal` 行；需按状态区分风险停手与正常收尾，避免后续开放 API 统计失真。
    2. 连发重试步不递增步号，`step_NNNN.jpg` 被覆盖导致前一帧截图丢失；需按尝试序号命名并保持日志引用一致。
    3. ZIP 导出后为计数回读整包，IO 翻倍；改为流式计数或跳过回读。
    4. 审计并移除 `AgentSettingsActivity` 两处与任务无关的合并行、`RuntimeLogUsage.summary()` 死代码。
    5. 每步写盘都递归统计留存树并解密配置取配额；按 spec 回退方案引入内存体积索引。
    6. 补风险/异常分支持久层、总字节精确性、仅日志裁剪、1001 提示、调低上限 UI 接线、adapter/VlmClient 原始响应填充测试。
    7. `t0122_code_f0008`：单任务裁剪只删截图文件却保留 `steps.jsonl` 对应行，导致截图引用失效、`stepCount` 与实存截图不一致；改为按步成对淘汰。
