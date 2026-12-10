---
tid: "t0146"
slug: "zero_install_atomic_skill"
title: "双平台零安装群控 Skill：混合发现与多设备操控规范"
kind: "entry"
created_at: "2026-12-09T23:40:45+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0146_zero_install_atomic_skill"
worktree: ""
review_level: "single"
review_limit: "5"
verify_limit: "5"
diff_anchor: "11c1d33c3b96747aa3a7893c32976326cf54d9dc"
spec_source_sha: "aec93e2e1d8f6996eacfeafac56cc6e9f8573f75"
depends_on: "t0151,t0156"
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 发现脚本三实现同契约：`find_devices.py` 为参考实现（标准库 UDP mDNS 解析 PTR + `/24` 并发探活合并去重 + `~/.omni-bot/devices.json` 按 `device_id` 合并缓存）；`find_devices.sh` 仅系统工具（curl 并发探活，dns-sd best-effort 加速 mDNS，有 python3 时仅缓存合并）；`find_devices.ps1` 纯 PowerShell/.NET（HttpClient 并发 + UDP 多播 mDNS，兼容 5.1/7+），三者 `--simulate` 输出九字段同构 JSON。
- SKILL 同步：`.repo_template/skills/omni-bot-api/SKILL.md` 新增「零安装发现与多机群控规范」五条（发现编组与 `PATCH /v1/device`、`keep_awake`、结构树优先与截图落盘直拉、多机并发/`tap_element`/`batch` 错峰与 409 独立退避、媒体/通知/亮屏与 bridge 501、风险开关三步红线）；用户分发副本 `assets/user_skill/omni-bot/SKILL.md` 仅删 `disable-model-invocation: true`，正文由 `test_user_skill_contract.py` 锁定与仓内一致且覆盖 `ROUTE_SPECS` 58 模板、零 Bearer/连接码残留。
- mock 探活测试适配：macOS loopback 仅可绑定 127.0.0.1（127.0.0.2 需特权别名，Errno 49），双设备改为同端口顺序两轮启动逐轮断言单设备解析，第二轮后断言 py 缓存双存；不改产品脚本接口。
- 真机发现缺陷修复：`find_devices.sh` 默认网段推导原解析 `route -n get default` 的 ifaddr 行，macOS 该输出无 ifaddr 且兜底误取 `interface:` 使探活落空（真机首跑 `[]`）；改为默认路由接口名 → `ifconfig` 取址，Linux 走 `ip route get … src`；`find_devices.ps1` 同步改为默认路由接口取址优先。修复后 sh/py 默认网段均真实发现 MEIZU20-96E3（`evidence/device_verify.json`）。
- AC-0003 真机闭环：仅用分发包脚本真实发现 bridge 真机 → `/v1/device`、`/v1/peripheral` 读状态（板在 Mac USB、手机侧 `transport=none` 如实回读，内置固件 0.5.0 与 sha256 一致）→ `POST /v1/actions/batch` 双 wait 步 200 `completed_steps=2` → `/v1/screenshot` 落盘 193121 字节 JPEG（720x1600）看图确认主屏幕后删除临时文件。
- AC-0004 偏差：无人值守仅一台真机，双设备区分以双 mock 解析+缓存合并、定向执行以单真机 discovered `base_url` batch 替代证明；第二真机并存补验立旁支草稿 t0167（同提交纯 task.md+progress.md，不改其状态）。
- AC-0004 等价口径独立确认：Round 2 复审指实质处置已接受、仅未打勾触发机器门禁 FAIL；用户于 2026-12-11T01:49:51+08:00 明确确认「接受等价口径并打勾」（双 mock 解析+缓存合并区分、单真机定向 batch，双真机补验承接 t0167 不冒充已验），AC-0004 文本正式改写为等价验收口径并打勾，确认记录见本行与 `evidence/device_verify.json`。
- Round 1 审查修复（general FAIL 6 条）：ps1 三处管道 `ConvertTo-Json` 改 `ConvertTo-JsonArray`（`-InputObject` + 空数组 `[]` 守卫）并删死代码 `Probe-Ip`；官方 pwsh 7.5.3 portable tarball 本机实跑 Parser 解析、`-Simulate` 与单设备 mock 探活（输出数组回归锁），Windows 原生 5.1/7+ 补验立 t0168；py 合并仅滤空串（busy=false 覆盖）、探活加总 deadline 与 64KiB 上限，并修复存量 `socket.gettime.monotonic` 误写（此前被异常吞没致 py mDNS 通道静默失效、探活通道兜底）；风险三步测试升级为同段顺序断言；按审查撤回全部 AC 打勾后仅复勾 AC-0001/0002/0003，AC-0004 保持不勾遗留 t0167。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-11T01:40:44+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0146_gen_f0001|important|遗留|AC-0004 撤回打勾不冒充并存证明，双真机补验承接|t0167|
|t0146_gen_f0002|important|已修|三处 ConvertTo-Json 改 -InputObject 数组转换，单设备探活输出数组回归锁|assets/user_skill/omni-bot/scripts/find_devices.ps1|
|t0146_gen_f0003|important|遗留|本机 pwsh 7.5.3 已实跑解析/simulate/单设备探活，Windows 原生双版本补验承接|t0168|
|t0146_gen_f0004|minor|已修|py 合并仅过滤空串，busy=false 按后到覆盖|assets/user_skill/omni-bot/scripts/find_devices.py|
|t0146_gen_f0005|minor|已修|风险段落确认语义与 PATCH→GET 顺序断言|tests/unit/test_user_skill_contract.py|
|t0146_gen_f0006|minor|已修|py 探活总 deadline+64KiB 上限，顺带修复存量 socket.gettime 误写致 mDNS 静默失效|assets/user_skill/omni-bot/scripts/find_devices.py|

### Round 2 (2026-12-11T01:46:22+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0146_gen_f0001|important|已修|用户确认等价验收口径入册，AC-0004 正式改写等价口径并打勾，双真机补验仍承接 t0167|docs/tasks/t0146_zero_install_atomic_skill/task.md|
|t0146_gen_f0007|minor|已修|PATCH 前必须在对话中确认同句语义邻接断言|tests/unit/test_user_skill_contract.py|

### Round 3 (2026-12-11T01:52:14+08:00)

Round 3 零 finding，verdict PASS（f0001 等价口径用户确认三处一致已消除，f0003 Windows 原生残余承接 t0168）。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足（AC-0004 按用户 2026-12-11T01:49:51+08:00 确认的等价验收口径；双真机真实并存补验仍承接 t0167）
- 测试：`pytest tests/unit/test_user_skill_contract.py` 5 passed（simulate 同构、ps1 静态契约、py/sh mock 子网探活双载荷、SKILL 同步与 58 路由覆盖）；全量 `test_cmd` 通过（Round 3 PASS 后复跑）：`pytest tests/unit` 481 passed、Gradle 双变体 assemble/package/JVM 单测/lint `BUILD SUCCESSFUL`、模板 contract 416 passed/1 skipped
- 黑盒：AC-0003 真机发现/device/peripheral/batch/screenshot 闭环与 AC-0004 偏差登记见 [`evidence/device_verify.json`](evidence/device_verify.json)；AC-0004 第二真机补验承接 t0167
- review：single 级 3 轮，Round 3 PASS（`review_general.md`，Round 1 FAIL 6 条已修/遗留处置，Round 2 仅 AC-0004 门禁项，用户确认等价口径后 Round 3 全消除、零新 finding）
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 交付零安装用户 Skill 包 `assets/user_skill/omni-bot/`（可自动触发 SKILL.md + py/sh/ps1 三平台零依赖双通道发现脚本）并同步仓内技能多机规范与全路由契约；finalization 更新 `README.md` 与 `docs/guides/open_api.md` 挂载指引。遗留只引 t0167、t0168。

### 长期文档闭环

- specs_index：`docs/specs/lan_bridge_fleet_control.md` front matter `tasks` 已含 t0146（实施前核对）；无 spike。
