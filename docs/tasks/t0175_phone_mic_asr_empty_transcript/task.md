# Task spec

## 背景

- 现象：t0169 语音段补验时，`POST /v1/voice/listen` 在手机麦克风已授权、强制 PHONE 模式、重启 App 清空单飞状态后仍返回 `timed_out=true` 空转录，`GET /v1/voice/transcript` 回读同样为空；Mac TTS 以大音量在手机数米内连播数遍均无转录产出。
- 影响：手动收音（API listen 与界面按钮共用 `triggerManualVoiceListen` 路径）不可用时，所有依赖手动收音转录的外部操控技能（群控语音下发、语音追问回答）都拿不到文本；外设按键/唤醒词路径走板载音频，不受此问题直接影响（本机板载麦缺失另计）。
- 根因：未定位（待查）。已排除：录音权限已授予（`RECORD_AUDIO granted=true`）、路由模式（AUTO 与强制 PHONE 均空）、单飞锁残留（强停重启后仍空）、发声时机（VAD 首句等待 3 秒 vs 发声延时多轮对齐后仍空）、环境声学（用户在场确认声音清晰可闻）。采集侧 AudioRecord 曾见 AudioStream 打开记录，但应用侧无 ASR 报错日志（`ObotPhoneMic`/`ObotOfflineAsr` 标签零命中），无法区分「采集静音帧被 VAD 丢弃」与「ASR 引擎空转返回空」。
- 测试缺口：现有手机麦单测覆盖 VAD 与注入式采集路径（JVM），无真机 AudioRecord→ASR 端到端用例；t0157 曾证静默语音超时与释放，但未证非静默语音转录成功。应补：真机手动收音转录成功用例（TTS 或真人）+ 采集帧 RMS/引擎状态可观测日志。
- 线索：复现见 t0169 evidence ac0003_voice（4 条尝试：AUTO 初始未授权、授权后 AUTO、强制 PHONE、重启清状态后干净尝试，均为 `timed_out` 空转录，`transcript` 回读同样为空）；验收复验口径：listen 转录非空且与随后 `GET /v1/voice/transcript` 回读同句一致（双回读一致才算通过）；排查方向：`voice_dialog_coordinator.startPhoneCapture` → `AudioRecordPhoneMicCapture`（VOICE_RECOGNITION 源、VAD 阈值 600/首等 3s）→ `OfflineAsrEngine`（sherpa Paraformer 预加载/转录失败静默路径）。
