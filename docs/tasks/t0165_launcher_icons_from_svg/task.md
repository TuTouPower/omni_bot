# Task spec

## 背景

- 来源：用户提供两个 SVG（仓根未跟踪文件 `blue-gradient-owl-icon (1).svg`、`gemini-svg (5).svg`），要求改名后放到合适位置、设为软件图标并打包进软件；欧宝测试使用纯白款并加黑底。
- 内容：蓝渐变猫头鹰 `blue-gradient-owl-icon (1).svg`（1000×1000，蓝青渐变 `#0F60E8→#0FA5EE→#16D7E5`、白色圆底、深蓝细节）设为欧宝主应用图标，`bridge`／`standalone` 双变体共享 `src/app/src/main` 资源，一套图标覆盖两变体；纯白 `gemini-svg (5).svg`（200×200，`#FFFFFF` 透明底 glyph）设为欧宝测试图标，adaptive 背景为纯黑。当前两应用 Manifest 均未声明 `android:icon`／`roundIcon`、无 `mipmap` 资源，桌面显示系统默认图标，本条补齐图标资源并在两应用 `<application>` 接入 `android:icon` 与 `android:roundIcon`，经构建打包进 APK。
- 落位与适配：源 SVG 先改 snake_case 名（如 `app_launcher_icon.svg`、`test_app_launcher_icon.svg`）留仓根之外合适位置作源文件，不留在仓根带空格括号的原名；Android 图标落各自 `src/main/res/mipmap-anydpi-v26/ic_launcher.xml` 与 `ic_launcher_round.xml` 加前景图。两应用 `minSdk` 均为 30 起，仅需 adaptive 图标；注意两图主体均接近画布边缘，前景须按 108dp 画布、66dp 安全区缩放留白，避免遮罩裁切主体。蓝渐变填充不支持 Android vector drawable 的纯色 path 填充，前景应栅格化为各密度 PNG 或另行验证可行的矢量方案，测试应用白 glyph 居中于安全区、黑底单独成背景层。图标资源名保持通用 `ic_launcher`，与 `t0163` 改名 obot（含包名改 `com.obot.app`）无冲突，仅需在该条执行后复核引用。
- 验证口径：两应用及双变体打包成功，APK 内含图标资源可由 `aapt2 dump badging` 复核图标引用，真机桌面核验欧宝为蓝渐变猫头鹰、欧宝测试为黑底白图标且主体不被裁切。
