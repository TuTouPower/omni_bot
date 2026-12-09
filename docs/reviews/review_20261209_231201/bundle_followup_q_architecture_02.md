# bundle_followup_q_architecture_02

## Summary

残留成立（就规格口径）：VIEW 深链入口本身并非误删残码——554147a（2026-12-01）有意引入为 NFC URI 的 matching deep link/ADB 模拟兜底（commit 原文 'the matching deep link'、HANDOFF '同时保留 VIEW 深链入口。用 ADB 模拟 NFC Intent 验证'），t0035（3f2851e）抽 WakeIntentRouter 时原样保留 VIEW->NFC 映射。但无任何 task/spec/blueprint 把 BROWSABLE 网页远程唤醒表述为既定产品形态：t0035 task.md:5,11,30 与 standalone_voice_assistant.md:33-36 只写 NFC 贴碰/USB 插入的物理拉起，blueprint architecture.md:27-28 明说 'WakeIntentRouter 只识别物理唤醒 Intent'。t0127（aea05bf）新增 NFC->手机麦耦合时直接继承该抹平：handleWakeIntent 只判 trigger==NFC（MainActivity.kt:358-362），VIEW 与真 NDEF 不可区分且 trigger 不传 host。落地分级：WakeTrigger 拆 PHYSICAL_NFC（NDEF/TAG_DISCOVERED）/PHYSICAL_USB/VIEW 三态，VIEW 仅 autoStandby 不开手机麦（或加确认门）；物理态再以 NFC extras（EXTRA_TAG/EXTRA_NDEF_MESSAGES）、USB EXTRA_DEVICE 与 UsbManager.deviceList+VID 交叉核对抬高伪造成本。targetSdk35 下无法密码学辨识：导出 Activity 对显式伪造 ACTION_NDEF_DISCOVERED/USB_DEVICE_ATTACHED 一律接收，浏览器向量靠动作分级即可关闭，App 显式伪造残余风险只能靠 extras/设备列表核对压低、不可根除（callingPackage 非 forResult 场景恒 null、getReferrer 仅归因不可作门禁，仓内此类 API 使用点均为零）。

## Findings

- [Medium][85] src/app/src/main/java/com/aiou/agent/service/wake_intent.kt:19 — VIEW->NFC 等权映射与 BROWSABLE 暴露超出 t0035/spec/blueprint 物理唤醒口径，非既定合法远程唤醒形态

    - ID: f_followup_arch02_01; verification: static
    - Evidence: wake_intent.kt:19-23（blame 3f2851e，t0035）将 ACTION_VIEW 与 NDEF/TAG_DISCOVERED 同映射 WakeTrigger.NFC，enum 仅 NFC/USB/NONE（:7）；AndroidManifest.xml:53-58 VIEW+BROWSABLE（blame 554147a6）挂 exported MainActivity; 554147a commit 原文 'the matching deep link' 与 HANDOFF '同时保留 VIEW 深链入口。用 ADB 模拟 NFC Intent 验证'——VIEW 定位为 NFC URI 匹配深链/ADB 兜底; docs/tasks/t0035_app_wake_auto_standby/task.md:5,11,30、docs/specs/standalone_voice_assistant.md:33-36 仅定义 NFC 贴碰/USB 插入物理拉起；docs/blueprint/architecture.md:28 'WakeIntentRouter 只识别物理唤醒 Intent'；全仓无远程/网页唤醒产品表述
    - Impact: 任意网页链接经 BROWSABLE VIEW 即可与真实碰卡同权进入 handleWakeIntent 自动待命，t0127 后条件满足时进一步开手机麦，物理证据边界在软件层被 URL 替代；真 NFC URI 在部分系统分发路径可能回落 VIEW 意图，移除 VIEW 支路前须真机核验 NTAG215 碰卡主路径是否恒走 NDEF_DISCOVERED。
    - Fix: 将 VIEW->NFC 等权映射认定为 554147a matching-deep-link 兜底在 t0035 固化、t0127 开麦耦合时未重分级的规格外残留并收口（分级方案见 f_followup_arch02_02）；移除/降级 VIEW 支路前真机核验 NTAG215 碰卡是否恒走 NDEF_DISCOVERED，避免误伤真 NFC 主路径。

- [Medium][90] src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:358 — WakeTrigger 拆 PHYSICAL_NFC/PHYSICAL_USB/VIEW 三态，VIEW 仅待命不开手机麦

    - ID: f_followup_arch02_02; verification: static
    - Evidence: MainActivity.kt:357-362（aea05bf，t0127 新增）开麦条件仅判 trigger==WakeTrigger.NFC 且外设已连或 phoneMicForced，triggerDetachedVoiceCapture()（:366-372）无参调 host，来源到 host 前抹平; WakeIntentRouterTest.kt:19 断言 VIEW 得 WakeTrigger.NFC；WakeAutoStandbyTest.kt:287-289 wakeIntents() 以 VIEW 列首作唤醒代理、:204 用 ACTION_NDEF_DISCOVERED 断言强制手机麦开 detached 采集
    - Impact: 现行单 trigger 判等使浏览器 VIEW 向量与真 NDEF 共用开麦权限，无法按来源收紧任何一级强度；USB 触发则永不开麦、NFC 触发必开麦，强度由枚举名而非证据决定。
    - Fix: WakeTrigger 拆 PHYSICAL_NFC（NDEF/TAG）/PHYSICAL_USB/VIEW：VIEW 只 autoStandby 不调 triggerDetachedVoiceCapture()（或停主界面待用户确认），MainActivity.kt:358 开麦条件收紧为 PHYSICAL_NFC（产品若保留板载外设经 USB 唤醒开麦需另定 USB 支路）；同步改 WakeIntentRouterTest 与 WakeAutoStandbyTest.wakeIntents 语义并更新 docs/blueprint/architecture.md:27-28 表述。

- [Medium][80] src/app/src/main/AndroidManifest.xml:42 — targetSdk 35 下导出 Activity 显式伪造 NDEF/USB 意图不可密码学辨识，仅可按动作分级关闭浏览器向量

    - ID: f_followup_arch02_03; verification: static
    - Evidence: AndroidManifest.xml:42-43 MainActivity exported=true 且 launchMode=singleTask；wake_intent.kt:15 USB 仅凭 action、:17-23 仅校验 scheme/host 后按 action 全收，任意 App 显式 Intent(ACTION_NDEF_DISCOVERED/ACTION_USB_DEVICE_ATTACHED, aiou://wake) 可直达 handleWakeIntent; 仓内 grep callingPackage/getCallingPackage/getReferrer/EXTRA_TAG/EXTRA_NDEF_MESSAGES/EXTRA_DEVICE/UsbManager.deviceList 在 src 内均无命中；src/app/build.gradle.kts:13 targetSdk=35
    - Impact: 按动作分级只能关闭浏览器 VIEW 向量，不能根除 App 显式/隐式伪造 NDEF/USB 的残余风险；若宣称已辨识物理起源将高估证据强度，审计与规格须显式接受残余风险或以签名级权限/不可达开关收口。
    - Fix: 物理态加可辨识信号核对：intent.component==null 仅排除显式伪造（隐式伪造 NDEF 仍可达）；NFC 要求 EXTRA_TAG/EXTRA_NDEF_MESSAGES 与 data 一致（extras 可伪造，仅抬门槛）；USB 以 EXTRA_DEVICE 核对 UsbManager.deviceList 且 VID=0x303A（可验实体在场，最强）；getReferrer 仅作 VIEW 归因日志，callingPackage 对非 startActivityForResult 启动恒 null 不可作门禁；残余风险在规格中显式接受或以签名级权限收口，不得宣称已辨识物理起源。

## evidence

```json
[
  "git show 554147a（2026-12-01，feat: add NFC and USB launch triggers）：commit 原文 'Handle aifei://wake NDEF tags, the matching deep link, and USB device attach events'，同提交 HANDOFF.md 记 '同时保留 VIEW 深链入口。用 ADB 模拟 NFC Intent 验证了 App 已打开时的触发'——VIEW 定位是 NFC URI 匹配深链与 ADB 模拟兜底，无远程唤醒表述",
  "git blame AndroidManifest.xml:53-58：VIEW+BROWSABLE 过滤器 blame 至 554147a6，2974c05 仅把 scheme aifei 改 aiou；manifest 同挂 NDEF_DISCOVERED（:48-52）与 USB_DEVICE_ATTACHED（:59-61），MainActivity exported=true（:42）",
  "docs/tasks/t0035_app_wake_auto_standby/task.md:5,11,30 与 docs/specs/standalone_voice_assistant.md:33-36 只定义 NFC 贴碰/USB 插入物理拉起；docs/blueprint/architecture.md:28 'WakeIntentRouter 只识别物理唤醒 Intent'；docs/specs、docs/tasks、docs/blueprint 内 grep 远程唤醒/BROWSABLE 深链唤醒无背书命中",
  "git blame wake_intent.kt:19-23 全部属 3f2851e（t0035 抽路由器）：ACTION_NDEF_DISCOVERED/TAG_DISCOVERED 与 Intent.ACTION_VIEW 同行映射 WakeTrigger.NFC，USB 仅凭 action（:15），路由器仅校验 scheme/host（:17-18），无来源字段——enum 只有 NFC/USB/NONE（:7）",
  "git show aea05bf（t0127）MainActivity diff：新增 'trigger==WakeTrigger.NFC && (peripheralState.connected || phoneMicForced) -> triggerDetachedVoiceCapture()'，即今 MainActivity.kt:357-362；triggerDetachedVoiceCapture()（:366-372）无参调 StandaloneAgentHost.triggerManualVoiceListen(appContext, store)，来源到 host 前完全抹平，USB 触发永不开麦、NFC（含 VIEW 伪装）开麦",
  "测试把抹平编入契约：WakeIntentRouterTest.kt:19 断言 VIEW 意图得 WakeTrigger.NFC；WakeAutoStandbyTest.kt:287-289 wakeIntents() 以 VIEW 列首作唤醒代理；其 :204 真机语义测试用 ACTION_NDEF_DISCOVERED 断言强制手机麦开 detached 采集，VIEW 支路无独立用例",
  "仓内平台可区分信号使用点为零：src 内 grep callingPackage/getCallingPackage/getReferrer/EXTRA_TAG/EXTRA_NDEF_MESSAGES/EXTRA_DEVICE/UsbManager.deviceList 均无命中（仅 AccessibilitySelfHeal.componentName）；targetSdk=35 见 src/app/build.gradle.kts:13"
]
```

## result

```json
"confirmed"
```
