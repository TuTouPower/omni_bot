# Task review t0167（reviewer_focus: 通用）

- task：`t0167_two_device_fleet_reverify`
- spec：`docs/tasks/t0167_two_device_fleet_reverify/task.md`
- diff_anchor：`8ae448b8b86cccaa43a2fad47d139b0264cdc8cb`
- target：`git diff 8ae448b8b86cccaa43a2fad47d139b0264cdc8cb`
- round：1
- reviewed_at：2026-12-11T20:53:57+08:00

reviewed_scope: 9958e6cf902189fd

## Findings

无（零 finding）。

## 结论

- 本轮新发现：0 条
- 未进表的提示：无。已扫规格合规、实现正确性、安全、契约·类型、性能·资源、架构·可维护性、健壮性·可观测、测试·文档一致性七视角；diff 仅文档与证据文件（`docs/specs/lan_bridge_fleet_control.md` 登记 t0167、`evidence/device_verify.json` 新增、`progress.md` 与 `task.md` 打勾），零代码变更，与「不改群控生产代码」非范围一致。
- AC-0001 核查：`evidence/device_verify.json:5-10` 两台 `device_name`/`device_id`/`base_url` 逐台不同、同为 `standalone`；`find_devices.sh` 一次列齐 2 台（`device_id`/`base_url`/`edition`/`discovery_source=probe` 可区分），`find_devices.py` 同口径复跑列齐同样 2 台且 `device_name`/`device_id` 一致。评审只读核对脚本字段来源：`assets/user_skill/obot/scripts/find_devices.py:138-145` 与 `find_devices.sh:41-49` 均从 health 逐字段取出 `device_group`/`board_name` 并以空串为缺省，故证据中 `device_group`/`board_name` 空串（`:9` 注明「当时快照 peripheral_link 未报板名，如实为空」）是如实呈现而非漏报或伪造板名，满足 AC-0001「无板侧为空」。
- AC-0002 核查：`evidence/device_verify.json:15-17` 定向 batch 回执 http 200、`ok`、`completed_steps` 2（launch `com.obot.testapp` + wait 900ms、`expect_package=com.obot.testapp`），红米回读前台为 `com.obot.testapp`/`TestHomeActivity`；魅族侧 `topResumedActivity` 记录前后逐字一致（`117116306 com.obot.testapp/.TestHomeActivity t6602`，含实例号与任务号，即使与红米目标同包，未触达实例不变亦可区分新启动）、`health busy` 前后 `false`，红米动作后 `busy false`，未触达证据成立。
- HyperOS 弹窗处置：`evidence/device_verify.json:13-14` 与 `progress.md:33` 透明记录两处系统确认——USB 安装确认倒计时弹窗点「继续安装」装入自有测试应用、安全中心「欧宝想要打开欧宝测试，是否允许？」点「始终允许」放行，且首轮 batch 因 `expect_package` 不匹配中止（`EXPECT_PACKAGE_MISMATCH`）亦如实登记、未被抹除。两机均为设备所有者自有测试机、目标仅自有测试应用，点「始终允许」是所有者经标准系统授权路径的明确授权动作，非绕过或代第三方放行安全机制，不构成安全 finding；放行后 clean batch 成功与「后续定向 launch 不再拦截」（`progress.md:33`）互证。
- 总体判断：两条 [deploy] AC 打勾均有落盘证据支撑且与脚本字段实现、零代码变更范围、spec 登记一致，无未解决 critical/important，PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。依赖 `evidence/device_verify.json:5-10` 落盘证据（双脚本列齐两台、标识字段逐台可区分、group/board_name 空串如实），评审以脚本源码核对字段来源与空串缺省后采信，未重跑真机发现。
- AC-0002：TICK-VALID，trust_prior。依赖 `evidence/device_verify.json:13-17` 落盘回执与回读（红米 batch 200/completed=2 且前台为测试应用、魅族 topResumedActivity 前后逐字一致且 busy=false），评审未重跑真机动作。

coverage = 0/2

建议合并前人工抽查 trust_prior 项。

verdict: PASS
