# bundle_followup_q_architecture_03

## Summary

必须建统一敏感出口收口。逐跳：源头 captureOnDemandShot 仅 CaptureGate 锁屏/熄屏硬门（capture_gate.kt:4-5；AiOuAccessibilityService.kt:221,371-372）加系统错误码6受保护帧（:313-317），completeOnDemandBitmapShot（:288-311）无 passwordField 入参，普通密码页非 FLAG_SECURE 即出 JPEG。任务环 VLM 跳：riskGuardEnabled=true 时 pre/post RiskGuard 在 decider 前消费 locked/secure/password（local_agent_runtime.kt:90-102,120）本跳一致，但开关关闭仅锁屏底线保留（agent_observation_runtime.kt:124-133），VlmClient/VlmRequestBuilder 自身零信号门、仅 tier 决定附图且三信号只拼文本（vlm_client.kt:30-32；vlm_protocol.kt:190-191,246-253）——以放行密码输入的同一开关捆绑密码屏送远端。落盘跳：decide 后 appendStep 无条件 writeScreenshot 解码写 jpg（runtime_log_store.kt:188,587-606），password_field 只记布尔不拦图；risk_pause 更以 frames.latest()/cachedFrame 主动捕帧落盘（local_agent_runtime.kt:92,100），信号用于停手却不用于停存。API 跳：captureObservation 无 RiskGuard，includeScreenshot 即回 screenshot_base64（standalone_agent_host.kt:645-669；standalone_open_api_runtime.kt:58-63），元素文本可脱敏而图永不脱敏；运行日志截图下载端点按步直出 JPEG 不回查 steps_jsonl 的 password/secure 标记（open_api_controller.kt:541-545）。剪贴板三跳均 newPlainText 无敏感标记（全仓主码 clearPrimaryClip/EXTRA_IS_SENSITIVE 零命中）：粘贴写入后仅删暂存表（android_text_sinks.kt:484-494），Token 复制无清除定时（AgentSettingsActivity.kt:967-977），MainActivity 任务摘要的 1.5s clearCopyRunnable 仅清 copiedRecordId/渲染状态不碰剪贴板本体（MainActivity.kt:90-96,788-789），正文滞留至被覆盖。共 9 个目的地跳中 8 跳在可达模式下不一致；目的地分级现状仅文本面有开关分态，图/盘/API/剪贴板各自无策略，必须收口为信号×目的地矩阵统一出口并与 riskGuard 开关解耦。备份子问单独 insufficient（见 findings）。

## Findings

- [High][90] src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:288 — 截图/剪贴板/Token敏感出口无统一信号×目的地收口，passwordField在图/盘/API/剪贴板待遇不一致

    - ID: f_followup_arch03_01; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:288-311 completeOnDemandBitmapShot无passwordField入参，普通密码页非FLAG_SECURE即出JPEG；错误码6才SecureBlocked（:313-317）; src/app/src/main/java/com/aiou/agent/agent/vlm_protocol.kt:190-191,246-253 locked/secure/password只拼文本，附图唯一条件为tier，vlm_client.kt:30-32零信号门；agent_observation_runtime.kt:124-133 guard关闭仅locked保留; src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:188,587-606 appendStep无条件writeScreenshot写明文jpg，password_field只记布尔；local_agent_runtime.kt:92,100风险停手仍frames.latest()/cachedFrame捕帧落盘; src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:645-669 captureObservation无RiskGuard，passwordField与screenshot_base64同对象返回；open_api_controller.kt:541-545日志截图下载不回查password/secure标记; src/app/src/main/java/com/aiou/agent/input/android_text_sinks.kt:489、ui/AgentSettingsActivity.kt:975、ui/MainActivity.kt:781-789三处setPrimaryClip均无敏感标记；MainActivity.kt:90-96 clearCopyRunnable仅清UI状态不碰剪贴板本体
    - Impact: 九个敏感目的地跳中八跳在可达模式下不一致：唯一分级开关riskGuardEnabled语义为动作拦截，却被远端图出口、明文落盘、API直出、剪贴板各自继承为放行语义，密码屏可送远端、可落盘、可经API取回，粘贴文本与Token在系统剪贴板滞留至被覆盖，从未经目的地逐一同意；locked最稳、secureFrame仅靠系统错误码、passwordField四目的地四种待遇。
    - Fix: 建统一信号×目的地出口并与riskGuard开关解耦：passwordField=true时默认不向远端附图、不落明文jpg（或加密/仅留布尔行）、API observation不回screenshot_base64、日志截图下载回查标记后拒绝或脱敏；secureFrame改主动信号消费而非被动错误码；剪贴板三写点共用一函数，API33+加EXTRA_IS_SENSITIVE，粘贴于Ctrl+V回调与回读完成后仅当仍为本请求时clearPrimaryClip，Token复制加定时自清，clearCopyRunnable改真清本体或更名；各目的地放行须显式字段（如用户确认后标记retention），不再借riskGuard开关顺带放行。

- [Medium][92] src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt:90 — 逐跳计数8/9目的地跳确认不一致，无完全干净出口，源头capture为共因不另计

    - ID: f_followup_arch03_02; verification: static
    - Evidence: 确认不一致8跳：VLM远端guard-off模式（vlm_protocol.kt:246-253）、appendStep（runtime_log_store.kt:188）、appendBlocked（runtime_log_store.kt:263-268）、API observation（standalone_agent_host.kt:645-669）、API日志下载（open_api_controller.kt:541-545）、剪贴板粘贴（android_text_sinks.kt:489）、Token复制（AgentSettingsActivity.kt:975）、任务摘要复制（MainActivity.kt:781-789）; src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt:90-102,120 VLM guard-on子模式在decide前消费三信号而一致，但同一出口guard-off即不一致，按出口计不一致、完全干净出口为0; 备份提取1跳未决单独计insufficient（见f_followup_arch03_03）；源头captureOnDemandShot passwordField不入参（AiOuAccessibilityService.kt:288-311）为共因，不重复计为目的地
    - Impact: 按出口计数下不存在可辩护为目的地分级已足够的跳：图/盘/API/剪贴板每类目的地均至少一模式绕过passwordField信号，收口验收须以九跳清单逐跳复核而非只修单点。
    - Fix: 以九跳清单为统一出口验收表，逐跳断言passwordField/secureFrame/locked的消费结果（送远端、落盘、API返回、剪贴板写入四类各一例），源头capture补passwordField入参或在出口统一拦截。

- [Low][35] src/app/src/main/AndroidManifest.xml:33 — allowBackup=false与dataExtractionRules在targetSdk35的确切生效范围证据不足

    - ID: f_followup_arch03_03; verification: static
    - Evidence: src/app/src/main/AndroidManifest.xml:33-34 allowBackup=false与dataExtractionRules共存，src/app/build.gradle.kts:12-13 targetSdk=35; src/app/src/main/res/xml/data_extraction_rules.xml:3-8 cloud-backup与device-transfer两节均仅exclude sharedpref，无file域排除; src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:460 runtime_logs位于filesDir，与secret_store.kt:97密钥快照noBackupFilesDir不一致; docs/reviews/review_20261209_231201/bundle_local_app_build_manifest_debug.md:67明记未真机验证device-transfer是否受allowBackup=false影响，:94断言其独立生效；bundle_local_agent_host_vlm_storage.md:70记确切范围未实测；全仓无官方文档引用与真机备份转移记录
    - Impact: 子问insufficient：若allowBackup=false同时压制两域则runtime_logs不外移，若仅压制云备份则device-transfer按规则文本含file域runtime_logs、可随换机迁移明文截图与goal/raw_response，两种读法仓内并存不可由静态证据判定；此未决项不改变必须收口的主结论。
    - Fix: 随统一收口消除歧义：日志移noBackupFilesDir或两节同步加file域runtime_logs exclude；以真机adb backup与换机转移核对allowBackup=false对两域的确切范围后再定案。

## evidence

```json
[
  "源头跳：CaptureGate.shouldCapture 仅 interactive 且非 keyguardLocked（service/capture_gate.kt:4-5）；captureOnDemandShotInternal 仅 canCapture 前置检查后 takeScreenshot（AiOuAccessibilityService.kt:221,248-278），错误码6才 SecureBlocked（:313-317），completeOnDemandBitmapShot 无条件编码 jpegBase64（:288-311），函数签名无 passwordField/secureFrame 入参；OnDemandFrameSource 同样只以 canCapture 加 SecureBlocked 分支（on_demand_capture.kt:82-109）",
  "文本面脱敏对照：ObservationIndexer 密码节点 label 与实际文本脱敏（observation_indexer.kt:81-99,131），保护字段放行才露原文——分态只覆盖文本通道",
  "VLM跳：LocalAgentRuntime.runSingleStep 在 acquireStepFrame 前（:90-94）与捕帧后、decide 前（:98-102,120）两次 checkRiskPause，guard 开启时 locked/secure/password 全消费；riskNotice 在 guard 关闭时仅 locked 保留、secure/password 直接放行（agent_observation_runtime.kt:124-133；risk_guard.kt:75-90）；VlmClient.decide 无信号检查直调 VlmRequestBuilder.build（vlm_client.kt:30-32），builder 中 locked/secure/password 只拼一行文本（vlm_protocol.kt:190-191），附图唯一条件为 tier==STRUCTURE_AND_IMAGE（:246-253）",
  "appendStep跳：decide 返回后才 runtimeLog.step（local_agent_runtime.kt:120-123），RuntimeLogSinkAdapter.step 无条件转 store.appendStep（runtime_log_store.kt:851-871），appendStep 以 writeScreenshot 解码写 jpg（:188）并记 password_field 布尔（:205-206），writeScreenshot 本体仅解码加原子移动、零信号参数（:587-606）",
  "appendBlocked跳：两次风险停手均 recordBlocked 携带 session.cachedFrame 或 frames.latest()（local_agent_runtime.kt:92,100），第一处即在 preSnap 命中密码框后仍新发一次截图；RuntimeLogSinkAdapter.blocked→appendBlocked 对 frame 非空即 writeScreenshot（runtime_log_store.kt:263-268,873-882），密码标记只写布尔（:259-260）",
  "API observation跳：StandaloneAgentHost.captureObservation 无 RiskGuard 调用，includeScreenshot 时 Success 即 screenshotBase64=shot.jpegBase64（standalone_agent_host.kt:645-652），passwordField 由 indexed 元素事后算出并与 screenshotBase64 同对象返回（:661-669），SecureBlocked 才置 secureFrame=true 且无图（:654-657）；StandaloneOpenApiRuntime.observation 原样输出 password_field 与 screenshot_base64（standalone_open_api_runtime.kt:58-63），allowProtectedFields 只切换元素文本脱敏（:44-47）",
  "API日志下载跳：open_api_controller.runtimeLogs 的 screenshots 分支按 taskId/step 调 reader.readScreenshot 直出 JPEG（open_api_controller.kt:541-545），不解析 steps_jsonl 中已落盘的 password_field/secure_frame 标记（runtime_log_store.kt:204-206,258-260），Token 持有方（鉴权在上游、_meta 单元外）可取回密码页截图",
  "剪贴板粘贴跳：TransientClipboardActivity.commitAndFinish 写 setPrimaryClip(aiou_input) 后仅 stagedTexts.remove 并 finish，onDestroy 只 fire 回调（android_text_sinks.kt:474-494），无 clearPrimaryClip、无敏感标记；上游文本为 Agent 任意 Type，guard 关闭时含密码框文本（peripheral_actuator passwordFieldsAllowed 取反 riskGuard，agent 侧既有接线）",
  "剪贴板Token跳：AgentSettingsActivity.copyApiToken 以 newPlainText(欧宝开放 API Token, token) 写入后仅改状态文本（AgentSettingsActivity.kt:967-977），无 EXTRA_IS_SENSITIVE、无延迟清除、无仍属本 Token 的确认清除；全仓主码 grep clearPrimaryClip 与 EXTRA_IS_SENSITIVE 零命中（仅 docs/reviews 旧 bundle 记录该缺口）",
  "剪贴板摘要跳：MainActivity.copyTaskRecordToClipboard 写 formatForCopy(record)（task_notebook.kt:135-139 元信息+回复+小账本）后 postDelayed(clearCopyRunnable,1500)（MainActivity.kt:781-789），但该 Runnable 本体仅 copiedRecordId=null、lastRenderedChatDigest 清空、render()（:90-96），全程不触 ClipboardManager——已核实 1.5s 只清 UI 标记，剪贴板正文不清、三跳中唯一看似有清除者实为假清除",
  "备份跳（配置面）：AndroidManifest.xml:33-34 allowBackup=false 与 dataExtractionRules 共存，application targetSdk=35/minSdk=30（src/app/build.gradle.kts:12-13）；data_extraction_rules.xml:3-8 的 cloud-backup 与 device-transfer 两节均仅 exclude sharedpref 路径点，无 file 域排除；runtime_logs 根为 filesDir（standalone_agent_host.kt:460），与密钥快照走 noBackupFilesDir（secret_store.kt:97）形成对照",
  "备份跳（仓内表述冲突）：docs/reviews/review_20261209_231201/bundle_local_app_build_manifest_debug.md:67 明记未真机验证 device-transfer 是否受 allowBackup=false 影响而按默认包含推断，:94 断言 allowBackup 只关云备份、device-transfer 独立生效；bundle_local_agent_host_vlm_storage.md:70 记确切生效范围未实测；docs/tasks/t0122.../review_code.md 另有 filesDir 不入云备份的旧表述。全仓 allowBackup/dataExtractionRules 命中仅上述数处，无 Android 官方文档引用、无真机备份转移验证记录"
]
```

## result

```json
"confirmed"
```
