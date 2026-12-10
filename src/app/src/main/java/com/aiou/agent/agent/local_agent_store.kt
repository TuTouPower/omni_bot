package com.aiou.agent.agent

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

internal class LocalAgentStore(
    context: Context,
    private val secrets: SecretStore,
    /**
     * 仅供并发回归用例注入的观察点：`updateConfig` 在锁内、transform 之后、落盘之前调用。
     * 生产构造不传（默认 null）。
     */
    private val beforePersist: (() -> Unit)? = null,
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("local_agent", Context.MODE_PRIVATE)

    fun loadSnapshot(): AgentState = synchronized(lock) { load() }

    fun loadConfig(): AgentConfig = loadSnapshot().config

    /**
     * 设备身份按需物化：老快照首次读取时补齐 `device_id`/`device_name` 并立即落盘固定。
     * 只由身份消费点（电脑控制、mDNS、设置页）调用，普通配置读取不产生写副作用。
     */
    fun deviceConfig(): AgentConfig = synchronized(lock) {
        val state = load()
        val ensured = DeviceIdentity.ensure(state.config, deviceModel())
        // 必须在同一把锁内做读-改-写：锁外先算再整份覆盖会静默回滚并发的 saveConfig。
        if (ensured != state.config) persist(state.copy(config = ensured))
        ensured
    }

    /**
     * 端点级字段更新：在锁内对最新快照执行 transform 后落盘，调用方只表达字段增量，
     * 不再锁外读快照再整份写回（否则并发 PATCH 会互相回滚）。
     * transform 返回 null 表示参数不合法，直接放弃写入。
     */
    fun updateConfig(transform: (AgentConfig) -> AgentConfig?): AgentConfig? = synchronized(lock) {
        val state = load()
        val latest = DeviceIdentity.ensure(state.config, deviceModel())
        val updated = transform(latest) ?: return@synchronized null
        beforePersist?.invoke()
        if (updated != state.config) persist(state.copy(config = updated))
        updated
    }

    fun saveConfig(config: AgentConfig) = update { it.copy(config = config) }

    fun loadRecords(): List<TaskRecord> = loadSnapshot().records

    fun clearRecords() = update { it.copy(records = emptyList()) }

    fun append(record: TaskRecord, nowMs: Long = System.currentTimeMillis()) = update { state ->
        val config = state.config
        state.copy(records = HistoryPruner.prune(
            listOf(record) + state.records,
            nowMs,
            config.historyMaxAgeDays * DAY_MS,
            config.maxHistory,
        ))
    }

    fun loadMemory(): Map<String, String> = synchronized(lock) { load().memory }

    fun putMemory(key: String, value: String, maxEntries: Int = Int.MAX_VALUE): Boolean = synchronized(lock) {
        val state = load()
        if (key !in state.memory && state.memory.size >= maxEntries) return@synchronized false
        persist(state.copy(memory = state.memory + (key to value)))
        true
    }

    fun removeMemory(key: String): Boolean = synchronized(lock) {
        val state = load()
        if (key !in state.memory) return@synchronized false
        persist(state.copy(memory = state.memory - key))
        true
    }

    fun exportBackup(passphrase: CharArray, filter: (AgentState) -> AgentState = { it }): String {
        val state = synchronized(lock) { load() }
        return AgentBackup.seal(filter(state).encode(), passphrase)
    }

    fun verifyBackup(backup: String, passphrase: CharArray) {
        decodedBackup(backup, passphrase)
    }

    fun restoreBackup(
        backup: String,
        passphrase: CharArray,
        merge: ((current: AgentState, replacement: AgentState) -> AgentState)? = null,
    ) {
        val replacement = decodedBackup(backup, passphrase)
        synchronized(lock) {
            persist(merge?.invoke(load(), replacement) ?: replacement)
            retireLegacy()
        }
    }

    private fun decodedBackup(backup: String, passphrase: CharArray): AgentState =
        AgentState.decode(AgentBackup.open(backup, passphrase))

    private fun update(transform: (AgentState) -> AgentState) = synchronized(lock) {
        persist(transform(load()))
    }

    private fun deviceModel(): String = runCatching { android.os.Build.MODEL.orEmpty() }.getOrDefault("")

    private fun load(): AgentState {
        val saved = secrets.read(STATE)
        if (saved != null) {
            val state = AgentState.decode(saved)
            retireLegacy()
            return state
        }

        val legacyConfig = AgentConfig(
            hidToken = secrets.read("hid_token").orEmpty(),
            scopeMode = prefs.getString("scope_mode", null)?.let(AgentScopeMode::valueOf) ?: AgentScopeMode.DAILY,
            announceSteps = prefs.getBoolean("announce_steps", false),
            maxSteps = prefs.getInt("max_steps", AgentConfig.DEFAULT_MAX_STEPS),
            stuckThreshold = prefs.getInt("stuck_threshold", AgentConfig.DEFAULT_STUCK_THRESHOLD),
            captureMaxShortSide = prefs.getInt("capture_short_side", AgentConfig.DEFAULT_CAPTURE_SHORT_SIDE),
            maxHistory = prefs.getInt("max_history", AgentConfig.DEFAULT_MAX_HISTORY),
            historyMaxAgeDays = prefs.getInt("history_days", AgentConfig.DEFAULT_HISTORY_MAX_AGE_DAYS),
        )
        val state = AgentState(
            config = legacyConfig,
            records = prefs.getString("task_records", null)?.let { AgentState.readRecords(JSONArray(it)) }.orEmpty(),
            memory = prefs.getString("user_memory", null)?.let { AgentState.readMemory(JSONObject(it)) }.orEmpty(),
        )
        if (prefs.all.isNotEmpty() || state != AgentState()) {
            persist(state)
            retireLegacy()
        }
        return state
    }

    private fun persist(state: AgentState) {
        val encoded = state.encode()
        check(AgentState.decode(encoded) == state) { "加密存储数据验证失败" }
        secrets.write(STATE, encoded)
        check(secrets.read(STATE) == encoded) { "无法读回已提交的加密存储" }
    }

    private fun retireLegacy() {
        if (prefs.all.isNotEmpty()) {
            secrets.ensureDurable()
            check(prefs.edit().clear().commit()) { "无法清理已迁移的配置" }
        }
        val legacyDebugSharePrefs =
            appContext.getSharedPreferences(LEGACY_DEBUG_SHARE_PREFS, Context.MODE_PRIVATE)
        if (legacyDebugSharePrefs.all.isNotEmpty()) {
            check(legacyDebugSharePrefs.edit().clear().commit()) { "无法清理已退役的电脑画面共享配置" }
        }
        secrets.retireLegacy()
    }

    internal companion object {
        private val lock = Any()
        private const val DAY_MS = 24L * 60 * 60 * 1000
        private const val LEGACY_DEBUG_SHARE_PREFS = "screen_receiver"
        const val STATE = "agent_state"
    }
}
