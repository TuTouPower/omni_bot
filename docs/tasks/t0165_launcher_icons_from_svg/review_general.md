# Task review t0165（reviewer_focus: 通用）

- task：`t0165_launcher_icons_from_svg`
- spec：`docs/tasks/t0165_launcher_icons_from_svg/task.md`
- diff_anchor：`81878eb40c7351485834e3b0e9a02f01c9fd758d`
- target：`git diff 81878eb40c7351485834e3b0e9a02f01c9fd758d`
- round：1
- reviewed_at：2026-12-11T04:17:35+08:00

## Round 1

reviewed_scope: 35cff1be8cc97ff3

### Findings

#### t0165_gen_f0001 - 安全区与前景颜色回归断言弱于 AC-0002 口径

- 严重度：minor
- 锚点：AC-0002（前景主体 66dp 安全区、测试图标白 glyph 居中）
- 位置：`tests/unit/test_launcher_icons.py:119-139`
- 问题：`test_foreground_png_densities_and_safe_zone` 仅断言尺寸、四角单像素 alpha=0、中央三分之一存在 alpha=255 像素；不测不透明 bbox/半径是否落入 66dp 圆安全区，也不测前景颜色。前景若在边中点越出安全区、主体偏移但仍触及中央三分之一、或 testapp glyph 改黑，测试仍全绿。当前交付物经 reviewer 穷举像素复核合规（主应用 α>0 半径 ≤30.5dp 且无像素越过 33dp；testapp α=255 半径 ≤32.9dp、全部不透明像素纯白；α>0 抗锯齿边缘至 33.53dp，属恰填 66dp 设计的边缘像素），故不阻断本轮 AC-0002。
- 建议：补 alpha 半径/bbox 断言（允许 1px 容差）与 testapp 不透明像素纯白断言，替换或加强四角+中央抽样。

#### t0165_gen_f0002 - AC-0003 偏差承接登记与 t0171 正文不一致

- 严重度：minor
- 锚点：AC-0003（桌面视觉核验偏差登记、承接方）
- 位置：`docs/tasks/t0165_launcher_icons_from_svg/task.md:34`、`docs/tasks/t0171_obot_device_migration_verify/task.md:6`
- 问题：t0165 登记视觉段「承接 t0171」，但 t0171 正文内容 (1)-(3) 仅迁移/固件 meta/旧包处置，全目录无图标/桌面/launcher 视觉核验项（grep 复核）。t0171 晋升执行时该段可能无人认领。t0171 尚为 draft，偏差打勾本身经用户确认（`task.md:34` 时间戳），不阻断本轮。
- 建议：t0171 晋升时补一条「解锁后双应用桌面图标视觉核验（蓝渐变款/黑底白款、主体不裁切、截图留证）」，或修正 t0165 登记落点。

### 结论

- 本轮新发现：2 条（minor×2，无 critical/important）
- 未进表的提示：安全/契约/性能视角已扫 diff，无命中；解码器 `png_pixels`（`tests/unit/test_launcher_icons.py:20-71`）滤波器 0-4 与 Paeth 重建逐项核对正确，PNG 均为 8-bit RGBA 非交错（`file` 复核），断言非恒真。安全区数学复核：全画布按 108/66 缩放，主应用 viewBox 1000→1636.4（pad 318.2）、testapp 200→327.3（pad 63.6），实测 bbox 55.6%/61.1% 与推导一致；minSdk 30（`src/app/build.gradle.kts:19`、`src/testapp/build.gradle.kts:12`）下仅 `mipmap-anydpi-v26` adaptive XML 合规，round 与正图标同前景/背景符合契约范围；源 SVG 全仓仅 `assets/launcher_icon_sources/` 两文件，仓根原名无残留。无
- 总体判断：两应用 adaptive 图标资源链、Manifest 接入、颜色与前景 PNG 几何均经独立复核成立；AC-0003 偏差打勾有用户确认登记，仅余上述 minor。
- 系统性 follow-up：`t0171`（既有承接任务，见 f0002）

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。独立复跑 `aapt2 dump badging` 两 APK 均 `icon='res/mipmap-anydpi-v26/ic_launcher.xml'`，APK 内含 anydpi 两 XML 与五密度前景 PNG（bridge 变体 zip 同样核验）；`android:icon`/`roundIcon` 见 `src/app/src/main/AndroidManifest.xml:51-52`、`src/testapp/src/main/AndroidManifest.xml:10-11`。
- AC-0002：TICK-VALID，re_verified。穷举解码 10 张前景 PNG：尺寸合 108dp 口径，主应用半径 ≤30.5dp、testapp α=255 半径 ≤32.9dp 且纯白，背景色 `#0F60E8`/`#FF000000` 见各自 `values/ic_launcher_background.xml:3`。
- AC-0003：TICK-VALID，trust_prior。桌面截图未产出（安全锁屏），信偏差登记中用户确认时间戳（`task.md:34`）与 aapt2/像素替代证据，视觉段待 t0171 解锁后补验（承接项正文缺口见 f0002）。

coverage = 2 / 3

建议合并前人工抽查 trust_prior 项。

verdict: PASS

## Round 2 (2026-12-11T04:21:23+08:00)

reviewed_scope: 97143b61b81b1be1

### Findings

本轮无新增 finding（critical / important / minor 均为 0）。

### 结论

- 前轮 finding 复核：
    - `t0165_gen_f0001`：已消除。`tests/unit/test_launcher_icons.py:140-149` 对两应用五密度全部 alpha>0 像素计算距中心最大半径并断言 ≤ `width*34/108+1`，边中点越安全区（Round 1 场景）不再漏检；`tests/unit/test_launcher_icons.py:155-157` 主应用 (35%,30%) 采样点断言蓝分量 > 红分量+20；`tests/unit/test_launcher_icons.py:159-166` 测试应用中央三分之一 step 7 网格抽样不透明像素断言纯白 (255,255,255)，glyph 整体改黑不再全绿。
    - `t0165_gen_f0002`：已消除。`docs/tasks/t0165_launcher_icons_from_svg/task.md:34` 偏差登记承接方已改为 `t0172`；`docs/tasks/t0172_desktop_icon_visual_verify/task.md:5-6` 正文明确解锁后双应用桌面视觉核验（蓝渐变款/黑底白款、主体不裁切、截图留证），`docs/tasks/t0172_desktop_icon_visual_verify/progress.md:7` 为 draft 骨架（`task.py show t0172` 可解析）。
- 本轮新发现：0 条
- 未进表的提示：本轮为静态审查，未重跑测试/构建/aapt2；上列断言逻辑与资源路径经静态核对，图标资源相对 Round 1 未变。`docs/tasks/t0165_launcher_icons_from_svg/progress.md:56,58` 收尾报告两处仍写「承接 t0171」，与 `task.md:34` 及结果摘要 (t0172) 不一致；progress 为过程文件、不入指纹、不作证据，finish 前同步为 t0172 即可，不影响本轮判定。
- 总体判断：Round 1 两条 minor 均已消除，修复 diff 未引入新问题。
- 系统性 follow-up：`t0172`（已建 draft，承载 AC-0003 解锁后桌面视觉段）

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。静态核对 Manifest 图标 wiring 与 adaptive XML/前景引用断言（`tests/unit/test_launcher_icons.py:89-111`）及两应用 `mipmap-anydpi-v26` 与五密度 PNG 交付文件，相对 Round 1 资源未变。
- AC-0002：TICK-VALID，re_verified。`tests/unit/test_launcher_icons.py:140-166` 全密度 alpha 半径上界、主应用蓝渐变采样、测试应用中心网格纯白断言真实触达像素行为，背景色断言见 `tests/unit/test_launcher_icons.py:113-117`。
- AC-0003：TICK-VALID，trust_prior。桌面截图仍未产出（安全锁屏），信 `docs/tasks/t0165_launcher_icons_from_svg/task.md:34` 用户确认偏差登记与 `t0172` 承接正文，视觉段待解锁后补验。

coverage = 2 / 3

建议合并前人工抽查 trust_prior 项。

verdict: PASS

## Round 3 (2026-12-11T04:24:23+08:00)

reviewed_scope: f939d76ac183c4ac

### Findings

本轮无新增 finding（critical / important / minor 均为 0）。

### 结论

- 前轮 finding 复核：
    - `t0165_gen_f0001`：已消除（Round 2 已判，本轮静态复核仍成立）。`tests/unit/test_launcher_icons.py:140-149` 全密度 alpha 半径上界断言、`tests/unit/test_launcher_icons.py:155-157` 主应用蓝渐变采样、`tests/unit/test_launcher_icons.py:159-166` 测试应用纯白网格抽样均在交付 diff 中，未回退。
    - `t0165_gen_f0002`：已消除（Round 2 已判，本轮复核仍成立）。`docs/tasks/t0165_launcher_icons_from_svg/task.md:34` 承接 `t0172`，`docs/tasks/t0172_desktop_icon_visual_verify/task.md:5-6` 明确桌面视觉核验；Round 2 提示的 `docs/tasks/t0165_launcher_icons_from_svg/progress.md:56,58`「承接 t0171」已同步为 `t0172`。
- scope 复核：`review-status` 写入前为 `review_scope=stale`（末条指纹停在 Round 2 的 `97143b61b81b1be1`）；本轮重算当前指纹 `f939d76ac183c4ac` 与本轮 prompt 注入值一致。失效原因确认为旁支草稿排除集变化：`t0172` 现为合法 draft（`task.py show t0172` 可解析、`status: draft`，`docs/tasks/t0172_desktop_icon_visual_verify/progress.md:7`，实施笔记「无」骨架见 `docs/tasks/t0172_desktop_icon_visual_verify/progress.md:26-32`；`validate_draft_task_documents` 复核 problems 为空；目录纯新增仅 `task.md`+`progress.md`），自此进入 allowed-draft 排除集，指纹随之重算。`git status --porcelain -uall` 无未跟踪交付文件，相对 anchor 的交付 diff 仍为既有 26 文件。
- 本轮新发现：0 条
- 未进表的提示：本轮为静态审查，未重跑测试/构建/aapt2；相对 Round 2，交付内容（SVG 源、Manifest、adaptive XML、前景 PNG、背景色、契约测试）无变更，仅 `t0172` progress 骨架修正与 t0165 progress 措辞 t0171→t0172（过程文件，不入指纹）。无
- 总体判断：Round 1 两条 minor 持续消除，scope 失效仅由 t0172 合法化触发排除集变化，当前指纹与交付内容一致。
- 系统性 follow-up：`t0172`（已建合法 draft，承载 AC-0003 解锁后桌面视觉段）

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。静态核对 Manifest 图标 wiring 与 adaptive XML/前景引用断言（`tests/unit/test_launcher_icons.py:89-111`）及两应用 `mipmap-anydpi-v26` 与五密度 PNG 交付文件，相对 Round 2 资源未变。
- AC-0002：TICK-VALID，re_verified。`tests/unit/test_launcher_icons.py:140-166` 全密度 alpha 半径上界、主应用蓝渐变采样、测试应用中心网格纯白断言真实触达像素行为，背景色断言见 `tests/unit/test_launcher_icons.py:113-117`。
- AC-0003：TICK-VALID，trust_prior。桌面截图仍未产出（安全锁屏），信 `docs/tasks/t0165_launcher_icons_from_svg/task.md:34` 用户确认偏差登记与合法 draft `t0172` 承接正文（`docs/tasks/t0172_desktop_icon_visual_verify/task.md:5-6`），视觉段待解锁后补验。

coverage = 2 / 3

建议合并前人工抽查 trust_prior 项。

verdict: PASS
