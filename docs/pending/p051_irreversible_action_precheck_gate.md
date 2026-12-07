---
pid: "p051"
slug: "irreversible_action_precheck_gate"
status: "parked"
reason: "用户明确暂搁：当前未上线无外部用户，不可逆动作安全把关扩展暂搁，优先推进核心 Phone-Use Harness 升级"
---
# p051 不可逆动作执行前统一二次把关确认

- 来源：docs/research/ai_phone_agent_harness.md 调研提案（参考 nanoMuse / ghost checkpoints / GUI-Critic 执行前批判把关），用户明确指示将安全相关条目暂搁（park）。
- 内容：在既有支付、输密码、来电硬停手之外，将「删除、清空、解绑、授予敏感权限、向外部发送消息或发布评论」等不可逆动作统一纳入执行前二次把关机制；当用户原始任务指令未明确授权此类高风险不可逆操作时，在最后一步停手提示本人确认或语音追问，防止模型误触发不可撤回操作。当前项目未上线无外部用户，优先推进核心通用 Phone-Use Harness 升级，本项暂搁。
- 处理：不办
- 暂搁：用户明确暂搁：当前未上线无外部用户，不可逆动作安全把关扩展暂搁，优先推进核心 Phone-Use Harness 升级
