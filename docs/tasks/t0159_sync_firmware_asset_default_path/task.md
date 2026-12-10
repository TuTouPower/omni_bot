# Task spec

## 背景

- 现象：`scripts/sync_firmware_asset.py` 无参数同步时把内置固件写到旧路径 `src/app/src/main/assets/firmware/`，而双变体构建在 `src/app/build.gradle.kts` 中校验的是 `src/standalone/assets/firmware/`（16M）与 `src/bridge/assets/firmware/`（4M）；按 `testing.md` 字面步骤执行默认同步后，`verifyStandaloneBundledFirmware` 仍因资产缺失失败，须显式传 `--output` 才通过。
- 影响：每次无 worktree 软链的新环境（如主仓直接构建）按文档操作都会踩坑，误以为同步失效；误写到 `src/main/assets/firmware/` 的 16M 镜像还会与 bridge 变体按名合并的资产冲突风险（同名 `assets/firmware/`）。
- 根因：脚本常量 `DEFAULT_OUTPUT` 仍为双变体改造前的 `src/main/assets/firmware`（`scripts/sync_firmware_asset.py:21`），t0150 双变体拆分时未同步更新默认输出；`docs/blueprint/testing.md` 已描述 standalone 目标路径，与脚本默认不一致。已扫同类位点：脚本 `--check` 默认路径同源（`check_asset` 默认参数）、`fetch_asr_models.py` 目标路径已在 t0150 后迁 standalone 变体无此问题。
- 测试缺口：`tests/unit/test_firmware_asset_sync.py` 只覆盖合成清单/篡改检测，未断言默认输出等于 Gradle 校验的 standalone 目录。修复时补默认路径契约断言，并核对 `testing.md` 同步命令与脚本默认一致。
- 线索：2026-12-10 主仓合并后门禁复跑时实测复现（默认同步后 `verifyStandaloneBundledFirmware` 报缺清单，显式 `--output src/app/src/standalone/assets/firmware` 后通过）。
