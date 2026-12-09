---
did: "d0009"
slug: "meizu_adb_text_injection_ime"
created_at: "2026-12-08T22:30:00+08:00"
---

# d0009 魅族 20 经 ADB 向中文输入法注入文本需逐词空格上屏且禁止擅改用户输入法

- 来源：t0118 task 真机补验
- 结论：
    1. `adb shell input text` 不能注入非 ASCII 字符（`InputShellCommand.sendText` 直接抛 `NullPointerException`），中文任务无法用它一次写入。
    2. 搜狗九键（`com.sohu.inputmethod.sogou.meizu/.SogouIME`）会拦截 ADB 注入的字母并当作拼音组合；T9 下注入的字母序列与逐键拼音不一致，实测注入 `dakai` 得到「卡带」，无法保证得到目标文字。
    3. 可用的注入方式：切到英文模式后按单词注入，每个单词后发送 `KEYCODE_SPACE`（`adb shell input keyevent 62`）提交候选；不要一次性注入含空格长句（`adb shell` 会把空格拆成多个参数，需 `%s` 转义，且 T9 联想会把多个单词串成一个组合串）。
    4. 更可靠的产品内通道是 App 自身的无障碍文本注入（`NODE_SET_TEXT` / `IME_COMMIT_TEXT`），而不是改系统输入法。
    5. 默认输入法、启用列表、键盘布局与中/英模式均属用户个人设置；未经用户明确同意不得用 `ime enable` / `ime set` 或点按键盘切换键改动，确需变更须先征得同意并在操作后立即还原。
- 证据：2026-12-08 魅族 20（Android 16 / Flyme）+ t0118 worktree 真机操作：`adb shell input text '打开'` 抛 `NullPointerException: Attempt to get length of null array`；搜狗中文模式注入 `dakai` 后空格上屏为「卡带」；搜狗英文模式下 `hello` + `KEYCODE_SPACE` 正确上屏；一次性注入 `Open com.aiou.testapp ...` 因空格拆参仅写入 `Open`，改用 `%s` 后仍需逐词提交。
- 影响：后续真机自动化涉及文本输入时，`tests/e2e` 的字形注入辅助与人工操作均应按词注入并回读校验；Mac 侧旧 `chinese_input.py` 路由已随 t0128 退役；任何 `ime` 系统设置变更必须先进用户确认流程。
- 现状：有效
