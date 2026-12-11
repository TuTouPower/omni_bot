# Task review t0174（reviewer_focus: 通用）

- task：`t0174_testapp_icon_glyph_margin`
- spec：`docs/tasks/t0174_testapp_icon_glyph_margin/task.md`
- diff_anchor：`d842570d5037e8ca336221287c6c595c62aac682`
- target：`git diff d842570d5037e8ca336221287c6c595c62aac682`
- round：1
- reviewed_at：2026-12-11T19:20:29+08:00

reviewed_scope: f2673e8226f34eec

## Findings

### t0174_gen_f0001 - 边距断言绝对容差 58~62dp 宽于 AC-0001 的 ±1dp 口径

- 严重度：minor
- 锚点：AC-0001（字形直径 60dp，允许 ±1dp 栅格容差）
- 位置：`tests/unit/test_launcher_icons.py:186-187`（及 `:184-185` 差值 ≤2dp）
- 问题：当前五档 PNG 实测均为 60.0dp、无实际违规；但断言允许 testapp 直径至 62dp 且与欧宝差 2dp，未来 61~62dp 回归会假绿而仍违反 AC-0001 的 ±1dp 口径。旧锚点字形 66.0~66.67dp 仍会被该断言拒绝，故非恒真、仅容差偏宽。
- 建议：绝对区间收紧为 59~61dp，或保留 ≤2dp 差值断言同时收紧绝对区间。

## 结论

- 本轮新发现：1 条（minor 1 条，无 critical / important）
- 未进表的提示：无
- 总体判断：五档字形实测 60.0dp 留边、欧宝前景未改、真机截图视觉合规，规格/正确性/安全/契约/性能/架构/健壮性其余视角无命中，可 PASS（minor 不阻断）。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。独立脚本以 `png_pixels` 量测：testapp 五档画布 108/162/216/324/432px、包围盒直径均为 60.0x60.0dp、四边透明边距均为 24.0dp；欧宝五档亦为 60.0dp，差值 0.0dp ≤2dp。
- AC-0002：TICK-VALID，trust_prior。本人查看 `evidence/launcher_desktop_after.png`：黑底「欧宝测试」白色字形四周留明显黑边、不触图标边缘，视觉大小与上方白底蓝色欧宝图标相当；依赖实施侧桌面截图证据，reviewer 未独立部署操作设备。
- AC-0003：TICK-VALID，re_verified。运行 `python3 tests/unit/test_launcher_icons.py -v` 4 项全过（含新 `test_testapp_glyph_margin_matches_app`）；锚点旧字形实测 66.0~66.67dp 会被新断言拒绝（非空壳）；欧宝前景五档 SHA-256 与锚点逐档一致，`src/app` 资源 diff 为空。

coverage = 2 / 3
建议合并前人工抽查 trust_prior 项

verdict: PASS

## Round 2 (2026-12-11T19:24:06+08:00)

reviewed_scope: fb7d8f14498e87bd

### 前轮 finding 复核

- t0174_gen_f0001：已消除。`tests/unit/test_launcher_icons.py:189-190` 已收紧为 59.0~61.0dp（含 `:187-188` 与欧宝差 ≤2dp 保留）；独立量测新五档均为 60.00dp，旧锚点五档 66.00~66.67dp 必被新断言拒绝，非恒真。

### 本轮新发现

0 条。按规格合规、实现正确性、安全、契约·Breaking、性能与资源、架构与可维护性、健壮性、测试可信、文档一致性九个视角扫当前 diff，无 critical / important / minor 命中。颜色反转经 `docs/tasks/t0174_testapp_icon_glyph_margin/task.md:7` 与 `docs/tasks/t0174_testapp_icon_glyph_margin/evidence/device_verify.json` 记为 2026-12-11 用户裁定，并已同步修订契约区 AC-0002 与非范围，非未授权变更；源 SVG 仅 `assets/launcher_icon_sources/test_app_launcher_icon.svg:2` fill 白→黑、路径不变，`src/testapp/src/main/res/values/ic_launcher_background.xml:3` 已为 `#FFFFFF`。

## 结论

- 本轮新发现：0 条
- 未进表的提示：截图同屏另有紫色安卓默认图标旧条目，非本 diff 引入，不影响新图标判定
- 总体判断：f0001 已修，颜色反转后五档 60dp 黑字白底，九视角无新缺陷，PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。以 `png_pixels` 独立全量扫描：testapp 五档均为 108/162/216/324/432px、包围盒 60.00x60.00dp、四边透明边距 24.0dp、不透明像素唯一值 (0,0,0)，与欧宝五档 60.00dp 差 0.0dp。
- AC-0002：TICK-VALID，trust_prior。本人查看 `docs/tasks/t0174_testapp_icon_glyph_margin/evidence/launcher_desktop_inverted.png`：右下欧宝测试为白底圆角图标内黑色猫头鹰字形、四周留白不触图标边缘，与上方欧宝蓝图标视觉相当；未独立操作设备，依赖该截图证据。
- AC-0003：TICK-VALID，re_verified。运行 `python3 tests/unit/test_launcher_icons.py -v` 4 项全过；新断言含 59~61dp（`:189-190`）、纯黑不透明像素（`:163-171`）、白底且排除旧黑底（`:120-121`），旧锚点 66dp 纯白 PNG 对三者均必红；欧宝五档前景 SHA-256 与锚点逐档一致，`src/app` diff 为空。

coverage = 2 / 3
建议合并前人工抽查 trust_prior 项

verdict: PASS
