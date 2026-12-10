package com.aiou.agent.api

import com.aiou.agent.agent.AgentAction
import com.aiou.agent.agent.AgentConfig
import com.aiou.agent.agent.ExecutionResult
import com.aiou.agent.agent.RuntimeLogReader
import com.aiou.agent.agent.VlmProbeOutcome
import com.aiou.agent.agent.VlmProfile
import org.json.JSONArray
import org.json.JSONObject

/** 端侧任务终态；id 由开放 API 层维护，与端侧运行日志任务 ID 分开。 */
internal data class ApiTaskResult(
    val status: String,
    val steps: Int = 0,
    val reply: String = "",
    val blockedReason: String = "",
    val notes: List<String> = emptyList(),
    val noteProgress: String? = null,
    val runtimeLogId: String? = null,
)

/**
 * 开放 API 与端侧能力的唯一接缝。生产实现由 StandaloneAgentHost 提供，
 * JVM 单测用内存替身验证鉴权、互斥与路由语义。
 */
internal interface OpenApiRuntime {
    fun isExecutionBusy(): Boolean

    /** 同步抢占任务槽；返回 false 表示端侧已有本地任务或原子操作。 */
    fun startTask(goal: String, onFinished: (ApiTaskResult) -> Unit): Boolean

    /** 在 ask_user 追问态续跑；返回 false 表示端侧拒绝或不处于追问态。 */
    fun submitFollowUp(answer: String, onFinished: (ApiTaskResult) -> Unit): Boolean

    /** 不可逆确认是否已过期（过期时续跑拒绝须终态化任务记录，t0112 f0012）；默认无过期语义。 */
    fun wasIrreversibleConfirmationExpired(): Boolean = false

    fun stopAll(): Long

    fun observation(includeScreenshot: Boolean): JSONObject

    fun execute(action: AgentAction): ExecutionResult

    fun peripheralJson(): JSONObject
    fun connectPeripheral(token: String?): Boolean
    fun disconnectPeripheral(): Boolean
    fun unpairPeripheral(): Boolean
    fun upgradePeripheralFirmware(token: String?): Boolean

    fun wakeWordsJson(): JSONObject
    fun selectWakeWord(wordId: String): Boolean
    fun speak(text: String): Boolean
    fun triggerListen(): Boolean

    fun historyJson(): JSONArray
    fun clearHistory()

    fun currentConfig(): AgentConfig
    fun saveConfig(config: AgentConfig): Boolean

    /**
     * 端点级字段读-改-写：在存储锁内基于最新快照执行 transform，只落盘 transform 结果，
     * 避免「锁外读快照 → 整份写回」回滚并发写入的其它字段。
     * 返回 null 表示 transform 拒绝写入（参数不合法）或落盘失败。
     */
    fun updateConfig(transform: (AgentConfig) -> AgentConfig?): AgentConfig?

    /** 持久设备身份：`device_id` / `device_name` / `device_group` 与版本身份。 */
    fun deviceJson(): JSONObject

    /** 二进制直出截图：只返回 JPEG 字节或类型化失败，绝不在错误分支携带图像正文。 */
    fun captureScreenshot(maxShortSide: Int, quality: Int): ApiScreenshot

    /** 可启动应用结构化列表；由实现按当前作用域模式追加 `DEV_TEST` 包名围栏。 */
    fun installedApps(query: String): List<Pair<String, String>>

    /** 与端侧体检同源的就绪状态；`bridge` 变体标记端侧 VLM 不适用。 */
    fun readinessJson(): JSONObject

    /** 最近审计记录（方法/路径/状态/来源/体积/耗时），不含请求体正文。 */
    fun auditEntries(limit: Int): JSONArray

    /**
     * 按当屏最新结构树解析点击目标；`signature` 为观测接口回传的内容签名，
     * 缺失时对 `@编号` 采用最近一次观测签名，页面已变化则返回 `Stale`。
     */
    fun resolveElement(target: String, signature: String?): ApiElementResolution

    fun executeElement(element: ApiElementResolution.Resolved): ExecutionResult = execute(element.action)

    /** 打开深链并按当屏回读前台包名；作用域围栏由实现执行。 */
    fun openUrl(uri: String): ApiOpenUrlResult

    fun clipboardRead(): String?

    /** 写系统纯文本剪贴板；API 33+ 附敏感标记，审计只记动作不记正文。 */
    fun clipboardWrite(text: String): Boolean

    fun memoryJson(): JSONObject

    fun putMemory(key: String, value: String): Boolean

    fun deleteMemory(key: String): Boolean

    /** 口令加密备份导出；失败返回 null。 */
    fun exportBackup(passphrase: String): String?

    /** 全量校验通过后原子替换；口令错误或载荷损坏返回 `REJECTED` 且现状零损坏。 */
    fun importBackup(backup: String, passphrase: String): ApiBackupImportResult

    /** 空闲态清空运行日志与截图并归零配额统计；忙碌判定由调用方负责。 */
    /** null 表示本机执行槽被占用。 */
    fun clearRuntimeLogs(): Boolean?

    /** 最近一次语音转录（standalone 专用；bridge 路由在控制层前被 501 拦截）。 */
    fun voiceTranscript(): ApiVoiceTranscript

    /** 触发一轮收音并在有界时间内等待识别终态。 */
    fun listenForTranscript(timeoutMs: Long): ApiVoiceTranscript

    fun pointerPolicy(): String

    /** 锁内读-改-写：成功返回真实旧值（存储值），失败返回 null 且原值不变。 */
    fun replacePointerPolicy(value: String): String?

    fun themeMode(): String

    /** 锁内读-改-写：成功返回真实旧值（存储值），失败返回 null 且原值不变。 */
    fun replaceThemeMode(value: String): String?

    /** 收音源策略落盘后同步给语音运行时与固件。 */
    fun applyVoiceSourceMode()

    /** 配置落盘后按最新配置同步 HTTP 监听（端口热切换 / `api_enabled=false` 停服）。 */
    fun syncApiListener(expected: AgentConfig, reservedSocket: java.net.ServerSocket?)

    /**
     * 远程改名与编组：transform 在存储锁内基于最新快照执行，端点只表达字段增量，
     * 避免锁外旧快照把并发写入的同组字段回滚；落盘成功后刷新 mDNS 广播。
     */
    fun saveDeviceIdentity(transform: (AgentConfig) -> AgentConfig?): AgentConfig?

    fun probeVlm(profile: VlmProfile): VlmProbeOutcome

    fun runtimeLogReader(): RuntimeLogReader
}
