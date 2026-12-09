# bundle_followup_q_system_properties_03

## Summary

三链: (1)断连瞬时由传输层 commandEpoch+客户端 pending/stopEpoch+固件 frameLink 三重校验闭合,断连不触发重发;残窗为链路存活时 8s 回复超时同行同 id 重发、无固件去重。 (2)排队命令累计执行超 8s 看门狗 panic 静态可达,panic 后 RAM/会话清除并经 resetOnReconnect 收敛,panic 本身不置 invalid、不误判回滚,仅余 pending_verify 活锁与 5s 轮询迟到回滚窗。 (3)3s 控制超时迟到 mute 成孤儿,固件断连清除本可闭合,但 App 排队任务无 link/generation 校验可在重连后于新链重放,受 15s Vad 自动解除所限非永久静音。整体 confirmed(组合窗口可达),无真机时序证据,频率与耗时定级待真机注入。

## Findings

No findings.

## evidence

```json
[
  "链1-断连闭合: ble_gatt_transport.kt:173-179,152-157 断连回调先递增 commandEpoch 并向 commandReply/emergencyReply 投空串,exchange:434-442 poll 得空串即抛错退出 repeat 不重发;ble_hid_client.kt:259-267 markDisconnected 同步 stopEpoch++、pending.clear(),使 writeFrame:454 epoch/connected 检查与 isCurrent(id in pending,:147-149)失败;固件 hid_bridge.ino:850 按 frameLink==ownerLink 丢弃旧链队列帧。断连瞬时双执行子窗不可达。",
  "链1-超时重发残窗: ble_gatt_transport.kt:31,33,434-441 REPLY_TIMEOUT=8s、MAX_WRITE_RETRIES=1,poll 返回 null(链路仍在、epoch 未变、pending 未清)时同行同 id 重写;固件 hid_bridge.ino:849-871 执行前无 id 去重,recentReply:120-132 仅供 result 查询且 App 从不发送 result,首帧已执行仅回复迟到>8s 时 tap/click/swipe/back 双执行(f_bridge_01 本体)。stock App 由 commandLock:399 串行且单命令上限 hold<=5s(protocol.h:25-26)、swipe<=2s,迟到>8s 需 WiFi 客户端并行阻塞共享主循环(hid_bridge.ino:1007-1012 与 GATT 共用 runCommand)或通知丢失。静态可达性=低(stock App)/中(WiFi 并发或丢通知)。",
  "链1-急停/鉴权子窗: writeEmergency:411-420 仅递增 commandEpoch 不唤醒普通 slot,靠固件 handleControlDuringGesture:234-260 与 waitWhileControlling:291-300 每 10ms 轮询 interruptQueued 回 err gesture busy 中止在途手势;ble_abs tap 的 waitWhileControlling(0) 与 kAbs delay(60)(:402)窗口内 reset 延迟至下一轮询,有界。SessionAuthExpired 重发仅限公共 send(ble_hid_client.kt:151-167),bare err auth 经 control_session.h:56-68 在生成 Command 前返回即未执行,重发为首次执行;指针手势走 sendInGesture(:127-128)必 canRetry=false。静态可达性=低。",
  "链2-看门狗: hid_bridge.ino:81,802-804 WATCHDOG_MS=8000、trigger_panic,loop 顶:892 为常规唯一复位,waitWhileControlling:291-300 与 movePacedInternal:183-200 仅 delay 轮询不复位,processGattControlFrames:849 while(takeFrame) 与 WiFi:1007 while(client.available()) 批处理中途不回 loop 顶,两条 5s hold 串行=10s>8s 必 panic(f_firmware_06 本体)。stock App 被 commandLock+等回复串行、固件队列深度实际为 1 难达;WiFi 管道化多行或绕 App 锁的已鉴权 BLE 写(队列容量 4,gatt_control.h:26,132-148)可达。静态可达性=低(stock BLE)/中(WiFi 管道或双通道并发)。",
  "链2-panic 恢复与回滚: panic 重启清 RAM 会话/队列/pressed 态,10s 会话超时与断连经 control_session.h:18,62-68,94-105 与 hid_bridge.ino:930-934,908-920 统一 releaseAll;App 侧断连中断 poll 后 markDisconnected 置 resetOnReconnect,ble_bridge_session.kt:79-131 自动重连走 hello+reset,pointer_executor.kt:115-122 以 disconnectCount 变化清 cursorCounts 并重 home,不重发原手势。OTA Receiving 期 panic:set_boot_partition 仅 ota_service.h:209-225 endOta 后写,半写槽不激活、pending_verify 不置位,App 按失败收尾。pending_verify 期 panic 本身不 mark_invalid(仅 loop 顶 pollBootConfirm:79-103 执行),但每 boot 在 1s 确认点前被同队列再次 panic 可成 pending_verify 活锁;首批长命令使轮询迟到>=5s 且 voice 未就绪则回滚健康新固件,或 subsystemsReady=false(:811)首轮即回滚。静态可达性=低-中(计时依赖,无真机 setup/voice 初始化耗时证据)。",
  "链2-App 误判回滚疑点: ota_service.h:40-53 initBootState 以 esp_ota_get_last_invalid_partition 非空置 rollbackDetected_=true 且不清除,ble_ota_gatt.kt:282-293 evaluatePostBoot 对其无条件优先于 slotSwitched/shaMatched 返回 RolledBack;若该 ESP-IDF 状态跨后续成功升级粘滞则误报回滚。仓内未见清除语义核对,需真机连刷两次验证。静态定级=疑点待证,不单独计 confirmed。",
  "链3-孤儿静音跨断连重放: standalone_voice_runtime.kt:42-44,68-75 单线程 FIFO,submit().get(3s) 超时后 Future 从不 cancel,迟到任务仍执 writeVoiceControl;tts_controller.kt:116-138 确认失败时 muted 保持 false,releaseMuteIfIdleLocked:260-277 因 muted=false 不排尾随 unmute,链路内即孤儿(f_voice_07 本体)。固件侧断连本可闭合:voice_service.h:267-272 syncLink linkChanged 时 mute(false),:59-61,278-279 mute_ 按 link 打包丢弃旧链命令,App 任务在断连期执行经 ble_gatt_transport.kt:473-476 connected 检查空转;但 App 任务仅捕获 cmd 字节无 link/generation,若执行器被前序 8s ACK 等待占用而断连重连在任务执行前完成,迟到 'm' 于新链重放成功且仍无尾随 'u'。静态可达性=中(需 3s 超时+忙执行器+秒级重连三条件交错,无真机时序)。",
  "链3-非永久与反向分叉: 固件 Vad audio.h:184,191-205 muted 超 15s 自动解除(麦活时下次 muted(now) 查询即清),CMD_LISTEN 经 voice_service.h:285-287 先 mute(false) 再续听、下一轮确认播报亦可救,故非永久静音;panic/OTA 重启清固件 mute RAM 同样愈合,仅迟到 'm' 在回连后重放时再起 <=15s 窗。反向窗:固件断连/重启清 mute 而 App SpeechCoordinator.muted 在 active 播报中为 true、断连回调 ble_bridge_session.kt:42-47 不通知 voiceRuntime,重连后新 speak 经 tts_controller.kt:116 跳过 setMuted(true) 确认直接起播,需重叠播报交错。静态可达性=低。综合:重复执行=超时重发窗可达、永久静音=不可达(上限约 15s 活麦时长)、panic 误判回滚=panic 本身不触发。",
  "HOST 对照: scripts/firmware_flash.py:268-269 run_flash 写 flash 后无 verify-flash 直接 return、:368 报 flashed:true,与 run_rollback:304-317 有 verify-flash 不对称(f_hoste2e_01),主机刷入损坏镜像被掩盖时设备端 pending_verify 活锁/回滚易误读为固件自身故障;run_backup:163-177,190-193 直写目标文件加 write_text 清单非原子(f_hoste2e_02),中断摧毁旧备份使回滚源不可用,但 verify_backup 会拒坏备份不会静默回滚坏镜像。主机 hid_client.py:163-191 单命令等回复且无超时重发,不放大链1,仅 WiFi 管道化人工灌入可达链2。设备端 SHA 与 rollback 标记优先判定独立于主机回执,主机假成功只放大误判面。"
]
```

## result

```json
"confirmed"
```
