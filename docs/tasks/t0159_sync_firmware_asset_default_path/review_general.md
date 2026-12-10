# Task review t0159（reviewer_focus: 通用）

- task：`t0159_sync_firmware_asset_default_path`
- spec：`docs/tasks/t0159_sync_firmware_asset_default_path/task.md`
- diff_anchor：`6d4b63c65384af76eeb21a83504cd48c2f606253`
- target：`git diff 6d4b63c65384af76eeb21a83504cd48c2f606253`
- round：1
- reviewed_at：2026-12-11T02:34:25+08:00

reviewed_scope: 13818646d56c8dd1

## Round 1

静态审查（未跑 gradle/pytest），以相对 diff_anchor 的完整 diff 与当前工作树代码/测试/文档直接核对为准，不采信 progress 自述。

reviewed_scope: 13818646d56c8dd1

## Findings

本轮新发现：0 条。

## 结论

- 本轮新发现：0 条
- 未进表的提示：7 视角已扫（实现正确性、安全、契约·Breaking、性能与资源、架构与可维护性、健壮性与可观测、测试与文档一致性）——diff 仅脚本常量一行、新增契约单测与 task 状态，无生产逻辑面扩大；旧路径 `src/main/assets/firmware` 全仓扫仅历史文档与本 task 文本引用，无生产默认依赖残留；显式 `--output` 行为不变（diff 未触 `main` 分发与两函数体）；文件规模无异常。`docs/blueprint/testing.md:15` 无参同步描述本已指向 standalone 路径、与新默认一致，实施方「核对一致无需改文」属实。本轮未跑 gradle/pytest，执行类证据（全量 test_cmd、无参实跑、双变体 verify）为实施侧留证，相关 AC 按 trust_prior 披露。
- 总体判断：默认输出已与 Gradle standalone 校验目录同源字面一致，契约单测真实锁定常量与两函数默认且排除旧路径，无未解决 critical / important，PASS
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`scripts/sync_firmware_asset.py:21` DEFAULT_OUTPUT 为 standalone 目录；argparse `--output` 默认同常量（:225），无参分发 sync/check（:235-239）；`sync_asset` 默认同常量并写 `firmware.bin`/`manifest.json`（:146-161）、`check_asset` 默认同常量（:192-194）；显式 4M 路径由既有 `tests/unit/test_firmware_asset_sync.py:197-208` 断言同步与校验、diff 未触该逻辑。本轮未实跑无参同步，静态复验代码链与断言本身。
- AC-0002：TICK-VALID，re_verified。`tests/unit/test_firmware_asset_sync.py:211-224` 以正则解析 `src/app/build.gradle.kts:182` 的 `standaloneFirmwareDir` 字面 `src/standalone/assets/firmware`，断言 `DEFAULT_OUTPUT` 与 `sync_asset`/`check_asset` 默认均等于 `ROOT/src/app/<字面>` 且不含 `src/main/assets`。
- AC-0003：TICK-VALID，trust_prior。静态链一致：`docs/blueprint/testing.md:15` 无参命令生成 `src/app/src/standalone/assets/firmware/firmware.bin` 与 `manifest.json`，与脚本默认一致；`src/app/build.gradle.kts:211` 以 `standaloneFirmwareDir` 注册 `verifyStandaloneBundledFirmware`、:188-196 以 `--check --output <该目录> --flash-size 16M` 执行。Gradle 实跑 `BUILD SUCCESSFUL` 为实施侧在 `docs/tasks/t0159_sync_firmware_asset_default_path/progress.md` 留证，本轮按静态审查要求未跑 gradle，依赖该留证。

coverage = 2 / 3
建议合并前人工抽查 trust_prior 项

verdict: PASS

## Round 2 (2026-12-11T02:36:41+08:00)

静态复核（未跑 gradle/pytest）：Round 1 后仅 `progress.md` 处置表与收尾报告簿记变更，交付代码与测试相对 `diff_anchor` 未变；以完整 diff 与当前工作树代码/测试/文档直接核对为准，不采信 progress 自述。`review-status` 复算 scope=ok。

reviewed_scope: 13818646d56c8dd1

## Findings

本轮新发现：0 条。

## 结论

- 前轮 finding 复核：Round 1 零 finding，无待消除项；本轮 diff 复核确认修复与测试未变（见下），无修不彻底项，无撤回。
- 本轮新发现：0 条
- 未进表的提示：7 视角已扫（实现正确性、安全、契约·Breaking、性能与资源、架构与可维护性、健壮性与可观测、测试与文档一致性）——本轮相对 Round 1 交付面无代码/测试增量，仅过程文件簿记；`scripts/sync_firmware_asset.py:21` 默认值、`tests/unit/test_firmware_asset_sync.py:211-224` 契约单测与 Round 1 一致。范围指纹排除 `progress.md` 正文/处置表与本报告等过程文件，故簿记后指纹值不变（`13818646d56c8dd1`），系统复算 `review_scope=ok`，非审查后改动失效。本轮未跑 gradle/pytest，执行类证据为实施侧留证，AC-0003 按 trust_prior 披露。
- 总体判断：默认输出与 Gradle standalone 校验目录同源字面一致，契约单测真实锁定常量与两函数默认且排除旧路径，无未解决 critical / important，PASS
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`scripts/sync_firmware_asset.py:21` DEFAULT_OUTPUT 为 standalone 目录；`:148` `sync_asset` 默认同常量并写 `firmware.bin`/`manifest.json`、`:193` `check_asset` 默认同常量、`:225` argparse `--output` 默认同常量；显式 4M 路径由既有 `tests/unit/test_firmware_asset_sync.py:197-208` 断言同步与校验、diff 未触该逻辑。本轮未实跑无参同步，静态复验代码链与断言本身。
- AC-0002：TICK-VALID，re_verified。`tests/unit/test_firmware_asset_sync.py:211-224` 以正则解析 `src/app/build.gradle.kts:182` 的 `standaloneFirmwareDir` 字面 `src/standalone/assets/firmware`，断言 `DEFAULT_OUTPUT` 与 `sync_asset`/`check_asset` 默认均等于 `ROOT/src/app/<字面>` 且不含 `src/main/assets`。
- AC-0003：TICK-VALID，trust_prior。静态链一致：`docs/blueprint/testing.md:15` 无参命令生成 `src/app/src/standalone/assets/firmware/firmware.bin` 与 `manifest.json`，与脚本默认一致；`src/app/build.gradle.kts:211` 以 `standaloneFirmwareDir` 注册 `verifyStandaloneBundledFirmware`。Gradle 实跑 `BUILD SUCCESSFUL` 为实施侧在 `docs/tasks/t0159_sync_firmware_asset_default_path/progress.md` 留证，本轮按静态审查要求未跑 gradle，依赖该留证。

coverage = 2 / 3
建议合并前人工抽查 trust_prior 项

verdict: PASS

## Round 3 (2026-12-11T02:38:44+08:00)

静态复核（未跑 gradle/pytest）：Round 2 后唯一交付面增量为 `docs/specs/lan_bridge_fleet_control.md:4` front-matter `tasks` 登记新增 t0159–t0163、t0165、t0166；以相对 `diff_anchor` 的完整 diff 与当前工作树代码/测试/文档直接核对为准，不采信 progress 自述。本轮 `reviewed_scope` 取自本轮新鲜渲染 prompt 注入指纹；其变动仅因上述 spec 登记行纳入指纹计算（`progress.md` 正文与本报告为排除过程文件），非交付代码审查后改动失效。

reviewed_scope: 8b6672024e2f6f74

## Findings

本轮新发现：0 条。

## 结论

- 前轮 finding 复核：Round 1、Round 2 均为零 finding，无待消除项；本轮复核完整 diff，`scripts/sync_firmware_asset.py:21` 默认值与 `tests/unit/test_firmware_asset_sync.py:211-224` 契约单测与前两轮一致，未发现修不彻底或撤回项。
- 本轮新发现：0 条
- 未进表的提示：7 视角已扫（实现正确性、安全、契约·Breaking、性能与资源、架构与可维护性、健壮性与可观测、测试与文档一致性）——本轮增量仅 spec front-matter `tasks` 登记：`docs/specs/lan_bridge_fleet_control.md:3-4` 状态 `active` 且已含 `t0159, t0160, t0161, t0162, t0163, t0165, t0166`，所登 task 目录均存在，满足 finish 门禁「当前 task 须在 active spec 的 tasks 中」；该行不改变任何运行时行为、公开签名或配置键。脚本/测试/文档链与前两轮一致，无回归面。本轮未跑 gradle/pytest，执行类证据为实施侧留证，AC-0003 按 trust_prior 披露，与前两轮一致。
- 总体判断：spec 登记已补齐 t0159，scope 变动仅源于该登记行，交付代码与测试无回归，无未解决 critical / important，PASS
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`scripts/sync_firmware_asset.py:21` DEFAULT_OUTPUT 为 standalone 目录；`:148` `sync_asset` 默认同常量、`:193` `check_asset` 默认同常量、`:225` argparse `--output` 默认同常量，无参分发不变；显式 4M 路径由既有 `tests/unit/test_firmware_asset_sync.py:197-208` 断言同步与校验。本轮未实跑无参同步，静态复验代码链与断言本身。
- AC-0002：TICK-VALID，re_verified。`tests/unit/test_firmware_asset_sync.py:211-224` 以正则解析 `src/app/build.gradle.kts:182` 的 `standaloneFirmwareDir` 字面 `src/standalone/assets/firmware`，断言 `DEFAULT_OUTPUT` 与 `sync_asset`/`check_asset` 默认均等于 `ROOT/src/app/<字面>` 且不含 `src/main/assets`。
- AC-0003：TICK-VALID，trust_prior。静态链一致：`docs/blueprint/testing.md:15` 无参命令生成 `src/app/src/standalone/assets/firmware/firmware.bin` 与 `manifest.json`，与脚本默认一致；`src/app/build.gradle.kts:211` 以 `standaloneFirmwareDir` 注册 `verifyStandaloneBundledFirmware`。Gradle 实跑 `BUILD SUCCESSFUL` 为实施侧在 `docs/tasks/t0159_sync_firmware_asset_default_path/progress.md` 留证，本轮按静态审查要求未跑 gradle，依赖该留证。

coverage = 2 / 3
建议合并前人工抽查 trust_prior 项

verdict: PASS
