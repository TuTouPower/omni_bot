---
tid: "t0159"
slug: "sync_firmware_asset_default_path"
title: "同步脚本默认输出路径与双变体布局不一致"
kind: "bug"
created_at: "2026-12-10T18:11:10+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0159_sync_firmware_asset_default_path"
worktree: ""
review_level: "single"
review_limit: "5"
verify_limit: "5"
diff_anchor: "6d4b63c65384af76eeb21a83504cd48c2f606253"
spec_source_sha: "6d4b63c65384af76eeb21a83504cd48c2f606253"
depends_on: ""
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-11T02:27:15+08:00 | promoted: draft -> todo (review_level=single)
- 修复：`scripts/sync_firmware_asset.py` 的 `DEFAULT_OUTPUT` 由旧 `src/app/src/main/assets/firmware` 改为 standalone 变体目录 `src/app/src/standalone/assets/firmware`，与 `build.gradle.kts` 的 `standaloneFirmwareDir` 一致；`sync_asset`/`check_asset`/argparse 默认同源此常量，显式 `--output` 不变。`docs/blueprint/testing.md` 无参同步描述本已指向 standalone 路径，核对一致无需改文。
- 验证：新增 `test_default_output_matches_gradle_standalone_firmware_dir`（先红后绿：旧默认路径断言失败→修复后通过，解析 Gradle 字面值比对 `DEFAULT_OUTPUT` 与两函数默认参数）；`tests/unit/test_firmware_asset_sync.py` 10 passed；默认（无 `--output`）同步生成 standalone `firmware.bin`/`manifest.json` 且无参 `--check` 通过；`:app:verifyStandaloneBundledFirmware` 与 `:app:verifyBridgeBundledFirmware` 均 `BUILD SUCCESSFUL`。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round N (YYYY-MM-DDThh:mm:ss+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0000_code_f0000|critical/important/minor|已修/遗留/撤回|一句话|文件:行 / tNNNN|

### Round 1 (2026-12-11T02:34:25+08:00)

Round 1 零 finding，verdict PASS。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`tests/unit/test_firmware_asset_sync.py` 10 passed（含新增默认路径契约）；默认同步/无参 `--check` 实跑通过；Gradle 双变体固件校验任务 `BUILD SUCCESSFUL`；全量 `test_cmd` 门禁收尾复跑
- 黑盒：不适用（脚本默认路径契约，离线可测）
- review：single 级 Round 1 PASS 零 finding（指纹刷新 Round 2 后 finish）
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 同步脚本默认输出改至 standalone 变体固件目录并锁定 Gradle 字面一致性单测，后续无 worktree 软链的新环境按文档无参同步即可通过打包校验。

### 长期文档闭环

- specs_index：`docs/specs/lan_bridge_fleet_control.md` front matter `tasks` 已补登记 t0159–t0163、t0165、t0166；`docs/blueprint/testing.md` 同步步骤核对一致。无 spike。
