# Task spec

## 背景

- 现象：`scripts/sync_firmware_asset.py` 无参数同步时把内置固件写到旧路径 `src/app/src/main/assets/firmware/`，而双变体构建在 `src/app/build.gradle.kts` 中校验的是 `src/standalone/assets/firmware/`（16M）与 `src/bridge/assets/firmware/`（4M）；按 `testing.md` 字面步骤执行默认同步后，`verifyStandaloneBundledFirmware` 仍因资产缺失失败，须显式传 `--output` 才通过。
- 影响：每次无 worktree 软链的新环境（如主仓直接构建）按文档操作都会踩坑，误以为同步失效；误写到 `src/main/assets/firmware/` 的 16M 镜像还会与 bridge 变体按名合并的资产冲突风险（同名 `assets/firmware/`）。
- 根因：脚本常量 `DEFAULT_OUTPUT` 仍为双变体改造前的 `src/main/assets/firmware`（`scripts/sync_firmware_asset.py:21`），t0150 双变体拆分时未同步更新默认输出；`docs/blueprint/testing.md` 已描述 standalone 目标路径，与脚本默认不一致。已扫同类位点：脚本 `--check` 默认路径同源（`check_asset` 默认参数）、`fetch_asr_models.py` 目标路径已在 t0150 后迁 standalone 变体无此问题。
- 测试缺口：`tests/unit/test_firmware_asset_sync.py` 只覆盖合成清单/篡改检测，未断言默认输出等于 Gradle 校验的 standalone 目录。修复时补默认路径契约断言，并核对 `testing.md` 同步命令与脚本默认一致。
- 线索：2026-12-10 主仓合并后门禁复跑时实测复现（默认同步后 `verifyStandaloneBundledFirmware` 报缺清单，显式 `--output src/app/src/standalone/assets/firmware` 后通过）。

## 契约区

### 范围

- `scripts/sync_firmware_asset.py` 默认输出改为 standalone 变体固件目录，与 Gradle `verifyStandaloneBundledFirmware` 校验目录一致；无参同步与 `--check` 默认路径同源；显式 `--output`（bridge 4M）行为不变。
- 核对 `docs/blueprint/testing.md` 同步命令与脚本默认一致。
- 补默认路径契约单测，断言默认输出不指向旧 `src/main/assets` 且与 Gradle standalone 目录字面一致。

### 非范围

- 不改双变体校验逻辑、固件内容与分区表。
- 不改 `fetch_asr_models.py`（其路径已随 t0150 迁移）。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [x] AC-0001：无参数运行同步脚本后 standalone 目录生成 `firmware.bin` 与 `manifest.json`，无参 `--check` 退出 0；显式 `--output` 的 bridge 4M 同步与校验行为不变。
- [x] AC-0002：单测断言脚本默认输出目录与 `build.gradle.kts` 的 standalone 固件目录字面一致，且不等于旧 `src/main/assets/firmware`。
- [x] AC-0003：默认同步后 `:app:verifyStandaloneBundledFirmware` 通过（实测留证），`docs/blueprint/testing.md` 同步步骤与脚本默认一致。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

全部 AC 可自动测试。

## 上下文区

- 关联 spec：docs/specs/lan_bridge_fleet_control.md
- 来源：t0150 双变体拆分遗留；2026-12-10 主仓门禁复跑复现

### 有意不测

- bridge 变体默认路径：双变体设计即 bridge 显式 4M 同步，不设其默认路径。

### 测试策略

- `tests/unit/test_firmware_asset_sync.py` 补默认路径契约断言；无参同步/校验实跑与 Gradle verify 任务留证。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

无

### 风险与回退

- 风险：默认路径变更影响仍按旧路径调用的外部流程（仓内已扫无其他默认依赖；显式传参不受影响）。
- 回退：revert 本提交。

### 依赖与约束

无

### Finalization 时更新的 blueprint

- `docs/blueprint/testing.md`：同步命令核对（契约内完成）。
