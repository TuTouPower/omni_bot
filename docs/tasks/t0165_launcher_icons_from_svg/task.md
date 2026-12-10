# Task spec

## 背景

- 来源：用户提供两个 SVG（仓根未跟踪文件 `blue-gradient-owl-icon (1).svg`、`gemini-svg (5).svg`），要求改名后放到合适位置、设为软件图标并打包进软件；欧宝测试使用纯白款并加黑底。
- 内容：蓝渐变图标 `blue-gradient-owl-icon (1).svg`（1000×1000，蓝青渐变 `#0F60E8→#0FA5EE→#16D7E5`、白色圆底、深蓝细节）设为欧宝主应用图标，`bridge`／`standalone` 双变体共享 `src/app/src/main` 资源，一套图标覆盖两变体；纯白 `gemini-svg (5).svg`（200×200，`#FFFFFF` 透明底 glyph）设为欧宝测试图标，adaptive 背景为纯黑。当前两应用 Manifest 均未声明 `android:icon`／`roundIcon`、无 `mipmap` 资源，桌面显示系统默认图标，本条补齐图标资源并在两应用 `<application>` 接入 `android:icon` 与 `android:roundIcon`，经构建打包进 APK。
- 落位与适配：源 SVG 先改 snake_case 名（如 `app_launcher_icon.svg`、`test_app_launcher_icon.svg`）留仓根之外合适位置作源文件，不留在仓根带空格括号的原名；Android 图标落各自 `src/main/res/mipmap-anydpi-v26/ic_launcher.xml` 与 `ic_launcher_round.xml` 加前景图。两应用 `minSdk` 均为 30 起，仅需 adaptive 图标；注意两图主体均接近画布边缘，前景须按 108dp 画布、66dp 安全区缩放留白，避免遮罩裁切主体。蓝渐变填充不支持 Android vector drawable 的纯色 path 填充，前景应栅格化为各密度 PNG 或另行验证可行的矢量方案，测试应用白 glyph 居中于安全区、黑底单独成背景层。图标资源名保持通用 `ic_launcher`，与 `t0163` 改名 obot（含包名改 `com.obot.app`）无冲突，仅需在该条执行后复核引用。
- 验证口径：两应用及双变体打包成功，APK 内含图标资源可由 `aapt2 dump badging` 复核图标引用，真机桌面核验欧宝图标为蓝渐变款、欧宝测试图标为黑底白款且主体不被裁切。

## 契约区

### 范围

- 源 SVG 改 snake_case 落位仓内源目录 `assets/launcher_icon_sources/`（蓝渐变→`app_launcher_icon.svg`、纯白→`test_app_launcher_icon.svg`），原名不留仓根。
- 欧宝主应用（`src/app/src/main` 双变体共享）adaptive 图标：`mipmap-anydpi-v26/ic_launcher.xml` 与 `ic_launcher_round.xml`，前景为蓝渐变图案栅格 PNG（108dp 画布、66dp 安全区留白）+ 适配背景层。
- 欧宝测试应用 adaptive 图标：纯黑背景 + 纯白 glyph 前景 PNG 居中安全区。
- 两应用 `<application>` 声明 `android:icon`/`android:roundIcon` 指向 `ic_launcher`，构建打包进 APK。

### 非范围

- 不改应用名/包名（t0163 后仅复核引用，资源名保持通用 `ic_launcher`）。
- 不提供非 adaptive 旧密度图标（minSdk 30 仅需 adaptive）；不改 SVG 源视觉设计。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [x] AC-0001：两应用构建打包成功，APK 经 `aapt2 dump badging` 复核 `icon`/`roundIcon` 引用 `ic_launcher`，且 APK 内含对应 adaptive 资源与各密度前景 PNG。
- [x] AC-0002：前景 PNG 符合 108dp 画布留白口径（主体在 66dp 安全区内不被裁切），测试图标背景纯黑、白 glyph 居中（尺寸/像素抽检通过）。
- [x] [deploy] AC-0003：真机桌面核验：欧宝为蓝渐变款、欧宝测试为黑底白款且主体不裁切（launcher 截图留证）。（偏差登记：aapt2 badging 图标引用与前景 PNG 安全区抽检已证；解锁后桌面视觉核验因手机安全锁屏未达（与 t0157/t0163 同一已知阻断），承接 t0172；偏差打勾经用户于 2026-12-11T04:06:49+08:00 确认）

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

AC-0001/0002 可自动测试（构建 + aapt2/资源抽检）；AC-0003 依赖解锁真机，以桌面截图留证替代，登记于 `progress.md`。

## 上下文区

- 关联 spec：无
- 来源：用户提供两 SVG 并要求设为欧宝/欧宝测试图标打包（2026-12-11）

### 有意不测

- 非 adaptive 旧图标：minSdk 30 设备不支持该形态，不测。
- 视觉审美主观判断：以安全区几何抽检替代。

### 测试策略

- 构建打包 + `aapt2 dump badging` + 前景 PNG 尺寸/像素抽检；真机桌面截图核验。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

无

### 风险与回退

- 风险：SVG 渐变栅格化工具链可用性（执行前先验工具）；主体贴边被遮罩裁切（按安全区缩放）。
- 回退：revert 图标接入。

### 依赖与约束

t0163（改名后复核图标引用；资源名通用不变）

### Finalization 时更新的 blueprint

- 无
