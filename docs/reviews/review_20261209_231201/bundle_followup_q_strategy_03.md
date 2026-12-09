# bundle_followup_q_strategy_03

## Summary

仅按键/控制触发后的录音转写已真机验证，板载麦声学唤醒（WakeNet喊词、无按键）无任何真机验收记录。唯一接麦后真机人声转写成功记录是t0119（2026-12-09T01:56+08:00，断移动数据的魅族20，经外设麦克风手动收音说「打开设置」，识别成功并完成任务、60秒空闲释放；仅1句成功、无尝试分母/触发率），而代码语义中「手动收音」是App点击语音按钮后经BLE控制字节l开启免唤醒收听（或实体PTT/BOOT短按），均非WakeNet detect命中。声学路径在固件代码中存在（detect命中后trigger）且有host桩测，但全仓无喊唤醒词日期、条件、次数或成功率记录；2026-12-09当日t0127专门要求「板载唤醒词唤醒」的AC-0004被用户豁免实物验收、评审明示deploy项本身仍未执行并留待补测，t0095合并入t0127的验收链就此断裂。真机wake_list/wake_set记录仅证明模型切换与重启保留（麦到货前），t0118的🎙️嗨小欧截图实为键盘输入，testing.md接麦段落是操作步骤而非完成记录，t0093的wake指NFC拉起App、与声学无关。README称声学唤醒待补验对声学部分仍成立，仅「待INMP441到货」前提与已dropped的t0095引用过期。

## Findings

No findings.

## evidence

```json
[
  "[按键/控制触发·真机转写已验] docs/tasks/t0119_embedded_offline_paraformer_asr/progress.md:33 — 2026-12-09T01:56:00+08:00最终124MB APK装魅族20、关移动数据，经外设麦克风手动收音说「打开设置」，logcat记录offline paraformer model loaded、识别文本打开设置并完成任务、60秒后released after idle；量化仅1句成功、无尝试次数或触发率。未记唤醒词、未记detect命中，触发方式为手动收音而非声学喊词",
  "[按键/控制触发·真机转写已验·独立复核] docs/tasks/t0119_embedded_offline_paraformer_asr/review_test.md:19 — 独立复核logcat 01:56:50.725 loaded、01:56:54 com.aiou.agent启动com.android.settings、01:57:54.543 released after idle，证明转写与任务执行及型号SHA/JNI，仍无任何WakeNet检测日志或喊词记录",
  "[按键/控制触发·代码语义] src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:211-226 与 src/app/src/main/java/com/aiou/agent/voice/standalone_voice_runtime.kt:65 — openManualVoiceListen注释为用户在App内主动点击语音输入按钮开启收音，非手机麦时调用voiceControl.openFollowUpListen()，实现为submitVoiceControl(BleVoiceGatt.CMD_LISTEN)；手动收音在代码中是确定术语而非声学触发",
  "[代码路径·三路并存] src/firmware/hid_bridge/voice_service.h:360-363 声学路（detect==WAKENET_DETECTED才trigger）、:330-333 实体键路（pollButton短按且micReady时stream.trigger）、:285-286 控制路（BLE字节l时triggerFollowUp）三路汇入同一录音，代码存在不等于声学路已真机验收；声学detect仅host桩测覆盖（tests/unit/hid_session/arduino_stubs.h:315 return_detected桩）",
  "[声学未验·验收豁免] docs/tasks/t0127_dual_peripheral_mic_and_micless/task.md:43 AC-0004要求带麦单板板载唤醒词唤醒加离线转写，而docs/tasks/t0127_dual_peripheral_mic_and_micless/progress.md:112-117记AC-0004经用户豁免、按host单测和构建替代打勾、实物双形态留证待后续补测，review_test.md:297明示该deploy项本身仍未执行——这是接麦到货后最直接的声学未验记录（2026-12-09）",
  "[声学未验·到货前挂账] docs/tasks/t0039_esp32_unified_firmware_wakewords/progress.md:47 — 2026-12-03因INMP441尚未到货，将AC-004剩余接麦声学与按键录音实测挂账p034并明示绝不宣称已完成接麦声学实测（同文件:85黑盒段同义）",
  "[声学未验·到货前挂账] docs/tasks/t0042_app_voice_dialog_and_scope_modes/progress.md:42 — 2026-12-03因INMP441物理硅麦尚未到货，依赖物理硅麦人声唤醒与口头续答的现场实测不虚报、继续挂账p034/p035/p037待到货补验",
  "[声学与PTT触发率未验·无量化] docs/tasks/t0095_t034_device_audio_verify/task.md:19 — 未完成段明示唤醒词/PTT触发率、VAD、ADPCM清晰度等均需物理麦克风、无量化结果不能销账；progress.md:33处理为未开始待到货后逐项测量。其progress.md:20,35 dropped合并注称随t0119调通并统一在t0127验收，但t0127 AC-0004实际被豁免（见上条），合并链断裂",
  "[声学未验·十轮未测] docs/tasks/t0096_app_voice_device_verification/task.md:19 — 10轮真实INMP441唤醒-录音-ASR-TTS往返需重购到货后实测、保持todo；该task后以obsolete dropped（progress.md:20），无10轮完成记录",
  "[声学未验·人声唤醒挂账] docs/tasks/t0098_t038_offline_mac_free_agent_verify/task.md:19 — 未完成段明示重购INMP441到货后的真机人声唤醒发起、多轮免唤醒续答继续挂账（2026-12-06背景，到货后无补记销账）",
  "[控制面·非声学检测] docs/tasks/t0039_esp32_unified_firmware_wakewords/progress.md:45 与 docs/findings/d0001_esp_sr_wakenet9_clean_oob_crash.md:12 — 真机记录为wake_list/wake_set切换约41ms、非法词拒绝、硬件重启保留、同连接HID move/reset及模型clean崩溃修复重建，发生于INMP441未到货期，仅证明模型管理控制面，不证明喊词detect命中",
  "[控制触发·真机仅字节写入] docs/tasks/t0042_app_voice_dialog_and_scope_modes/progress.md:41 — 2026-12-03魅族20实测events=[m=true,u=true,l=true]证明同连接依次写出加密BLE控制字节成功，无人声续答转写；docs/findings/d0006_meizu_offline_tts_tail_guard.md:11-12仅证明手机离线TTS尾音109-121ms，与INMP441声学唤醒无关",
  "[按键/控制触发·真机打开收听] docs/tasks/t0129_ble_status_notify_and_hogp_wiring_tests/progress.md:36 — 2026-12-09真机点按主页🎙️后提示ESP32麦克风已开启免唤醒收听，证明控制触发打开板载收听窗，未记喊唤醒词、亦未在本条记一句完整转写结果",
  "[排除·键盘输入非语音] docs/tasks/t0118_ble_hogp_reconnect_and_hid_readiness_split/review_test.md:159 — AC-0005最终截图两条指令均标注键盘输入，未展示🎙️嗨小欧语音触发，语音链路证据不完整；该按钮本身是手动点击入口（src/app/src/main/res/layout/activity_main.xml:207 contentDescription为外设语音收音，MainActivity.kt:433-459点击后triggerManualVoiceListen并提示免唤醒收听），非声学喊词证据",
  "[声学未验·现行表述] README.md:105 — 已验证范围仅13词镜像烧录、蓝牙触控与相对回退、唤醒词切换与重启保留及同连接输入控制，接麦后的声学唤醒、收音清晰度和录音并发待补验；过时点仅在待到货前提与引用已dropped的t0095，声学待补验结论本身与全仓证据一致",
  "[流程·非完成证据] docs/blueprint/testing.md:72,107,114 — 合一固件验收步骤3要求分别用声学唤醒与按键录音核对、带麦形态要求喊唤醒词或长按实体键二选一、语音闭环要求接好INMP441后实测唤醒词发起任务并与p034/p035/p037统一销账；三处均为待执行规程，无日期、无通过记录、无触发率，其中107行更明示按键路可替代声学路验收",
  "[无关排除] docs/tasks/t0093_app_wake_device_verification/task.md:9 — 该task的wake指NFC标签aifei://wake与USB拉起App的无障碍自愈待命，非麦克风声学唤醒，与INMP441无关；docs/findings/d0003_meizu_ble_mt_touch_and_rel_mouse_coexist.md:12为BLE多点触控发现，同样不涉及声学唤醒",
  "[表述不可区分·须回源] docs/handoff.md:12 与 docs/tasks/t0119_embedded_offline_paraformer_asr/task.md:40 — handoff仅称经外设麦克风说「打开设置」离线识别完成，AC-0005原文称经外设麦克风唤醒说出中文，二者单读无法区分触发源；回源t0119 progress.md:33的手动收音及代码语义后归类为控制触发，且同日t0127唤醒词AC被豁免未执行（见上），故不构成声学已验"
]
```

## result

```json
"confirmed"
```
