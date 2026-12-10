package com.aiou.agent.api

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** 电脑控制开启期间对外广播的 mDNS 身份快照。 */
internal data class DiscoveryIdentity(
    val deviceId: String,
    val deviceName: String,
    val port: Int,
    val deviceGroup: String = "",
    val edition: String = LanDiscoveryTxt.EDITION_STANDALONE,
    /** 已连/已绑外设标识（板广播名或 MAC），未绑为 [LanDiscoveryTxt.PERIPHERAL_NONE]。 */
    val peripheral: String = LanDiscoveryTxt.PERIPHERAL_NONE,
    val link: String = LanDiscoveryTxt.LINK_NONE,
)

/**
 * `_aiou._tcp` 广播内容构造：纯函数，供 JVM 单测直接校验 TXT 键值与实例名。
 * TXT 记录只承载发现与编组所需的最小事实，不含口令、Token 或业务数据。
 */
internal object LanDiscoveryTxt {
    const val SERVICE_TYPE = "_aiou._tcp"
    const val KEY_DEVICE_ID = "device_id"
    const val KEY_DEVICE_NAME = "device_name"
    const val KEY_DEVICE_GROUP = "device_group"
    const val KEY_PORT = "port"
    const val KEY_EDITION = "edition"
    const val KEY_LINK = "link"
    const val KEY_PERIPHERAL = "peripheral"
    const val EDITION_STANDALONE = "standalone"
    const val EDITION_BRIDGE = "bridge"
    const val PERIPHERAL_NONE = "none"
    const val LINK_USB_CDC = "usb_cdc"
    const val LINK_BLE_GATT = "ble_gatt"
    const val LINK_NONE = "none"

    /** DNS-SD 实例名是单个 DNS 标签，上限 63 字节。 */
    private const val MAX_INSTANCE_NAME_BYTES = 63

    /** 单条 TXT 键值的上限是 255 字节。 */
    private const val MAX_TXT_VALUE_BYTES = 255

    fun instanceName(deviceName: String): String =
        truncateUtf8(deviceName.trim(), MAX_INSTANCE_NAME_BYTES).ifBlank { "aiou" }

    fun txt(identity: DiscoveryIdentity): Map<String, String> = linkedMapOf(
        KEY_DEVICE_ID to clamp(identity.deviceId),
        KEY_DEVICE_NAME to clamp(instanceName(identity.deviceName)),
        KEY_DEVICE_GROUP to clamp(identity.deviceGroup.trim()),
        KEY_PORT to identity.port.toString(),
        KEY_EDITION to clamp(identity.edition),
        KEY_LINK to clamp(identity.link),
        KEY_PERIPHERAL to clamp(identity.peripheral),
    )

    private fun clamp(value: String): String = truncateUtf8(value, MAX_TXT_VALUE_BYTES)

    /**
     * 按 UTF-8 字节截断并按码点回退：中文 1 字符最多 3 字节，按字符截断会超出 DNS 标签/TXT 上限，
     * 直接切字节又会留下半个字符。
     */
    internal fun truncateUtf8(value: String, maxBytes: Int): String {
        if (value.toByteArray(Charsets.UTF_8).size <= maxBytes) return value
        var end = 0
        var bytes = 0
        while (end < value.length) {
            val codePoint = value.codePointAt(end)
            val width = String(Character.toChars(codePoint)).toByteArray(Charsets.UTF_8).size
            if (bytes + width > maxBytes) break
            bytes += width
            end += Character.charCount(codePoint)
        }
        return value.substring(0, end)
    }
}

/** 广播注册 seam：生产实现走 `NsdManager`，JVM 单测用内存替身断言生命周期。 */
internal interface DiscoverableServiceRegistry {
    fun register(instanceName: String, serviceType: String, port: Int, txt: Map<String, String>)
    fun unregister()
}

/**
 * 广播发布器：只在身份签名变化时重注册；关闭（identity 为 null）时注销。
 * 实例名跟随 `device_name`，改名、链路切换与开关关闭都会触发一次注销/注册。
 */
internal class LanDiscoveryPublisher(
    private val registry: DiscoverableServiceRegistry,
) {
    private data class Signature(
        val instanceName: String,
        val port: Int,
        val txt: Map<String, String>,
    )

    private val lock = Any()
    private var published: Signature? = null
    private var generation: Int = 0

    fun sync(identity: DiscoveryIdentity?) {
        synchronized(lock) {
            if (identity == null) {
                stopLocked()
                return
            }
            val signature = Signature(
                instanceName = LanDiscoveryTxt.instanceName(identity.deviceName),
                port = identity.port,
                txt = LanDiscoveryTxt.txt(identity),
            )
            if (signature == published) return
            if (published != null) registry.unregister()
            registry.register(signature.instanceName, LanDiscoveryTxt.SERVICE_TYPE, signature.port, signature.txt)
            published = signature
            generation++
        }
    }

    fun stop() = synchronized(lock) { stopLocked() }

    fun isPublished(): Boolean = synchronized(lock) { published != null }

    fun publishedGeneration(): Int = synchronized(lock) { generation }

    private fun stopLocked() {
        if (published == null) return
        registry.unregister()
        published = null
    }
}

/** mDNS 注册状态：注册失败必须能被设置页/诊断读到，而不是静默消失。 */
internal enum class DiscoveryState {
    IDLE,
    REGISTERED,
    REGISTER_FAILED,
    UNREGISTER_FAILED,
}

/** `NsdManager` 的最小注册/注销接口：生产直连系统服务，JVM 单测可注入会抛异常的替身。 */
internal interface NsdRegistrationHost {
    fun registerService(
        serviceInfo: NsdServiceInfo,
        protocolType: Int,
        listener: NsdManager.RegistrationListener,
    )

    fun unregisterService(listener: NsdManager.RegistrationListener)
}

private class AndroidNsdRegistrationHost(private val manager: NsdManager) : NsdRegistrationHost {
    override fun registerService(
        serviceInfo: NsdServiceInfo,
        protocolType: Int,
        listener: NsdManager.RegistrationListener,
    ) = manager.registerService(serviceInfo, protocolType, listener)

    override fun unregisterService(listener: NsdManager.RegistrationListener) =
        manager.unregisterService(listener)
}

/** 生产实现：`NsdManager` 注册/注销，投递到主线程（Nsd 回调需要 Looper）。 */
internal class NsdManagerRegistry(
    context: Context,
    private val handler: Handler = Handler(Looper.getMainLooper()),
    private val managerProvider: (Context) -> NsdRegistrationHost? = { ctx ->
        runCatching { ctx.getSystemService(NsdManager::class.java) }.getOrNull()
            ?.let(::AndroidNsdRegistrationHost)
    },
    private val onState: (DiscoveryState, String?) -> Unit = { _, _ -> },
    private val retryDelayMs: Long = REGISTRATION_RETRY_DELAY_MS,
) : DiscoverableServiceRegistry {
    private data class Pending(
        val instanceName: String,
        val serviceType: String,
        val port: Int,
        val txt: Map<String, String>,
    )

    private val appContext = context.applicationContext
    private var listener: NsdManager.RegistrationListener? = null
    private var pending: Pending? = null

    /** 每次 register/unregister 递增：迟到的失败回调与重试不得作用于新一次注册。 */
    private var generation = 0
    private var retryScheduled = false
    private var unregisterRetryTarget: NsdManager.RegistrationListener? = null

    override fun register(instanceName: String, serviceType: String, port: Int, txt: Map<String, String>) {
        handler.post {
            generation += 1
            retryScheduled = false
            pending = Pending(instanceName, serviceType, port, txt)
            registerNow(managerProvider(appContext))
        }
    }

    override fun unregister() {
        handler.post {
            generation += 1
            pending = null
            val manager = managerProvider(appContext) ?: return@post
            unregisterNow(manager)
        }
    }

    private fun registerNow(manager: NsdRegistrationHost?) {
        val request = pending ?: return
        val attempt = generation
        if (manager == null) {
            fail("系统未提供 NsdManager，局域网发现不可用")
            scheduleRetry(attempt)
            return
        }
        unregisterNow(manager)
        val info = NsdServiceInfo().apply {
            serviceName = request.instanceName
            serviceType = request.serviceType
            port = request.port
            request.txt.forEach { (key, value) ->
                runCatching { setAttribute(key, value) }
                    .onFailure { Log.w(TAG, "mDNS TXT 写入失败 key=$key: ${it.message}") }
            }
        }
        val registration = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                if (attempt != generation) {
                    // 注册请求已被后续 register/unregister 取代：迟到的注册成功必须立即撤销，
                    // 否则 listener 已换新/已丢弃，这条广播就再没有注销入口（窄窗口残留）。
                    Log.i(TAG, "mDNS 迟到注册，立即撤销: ${serviceInfo.serviceName}")
                    runCatching { manager.unregisterService(this) }
                        .onFailure { Log.w(TAG, "mDNS 迟到注册撤销失败: ${it.message}") }
                    return
                }
                Log.i(TAG, "mDNS 已注册: ${serviceInfo.serviceName}")
                onState(DiscoveryState.REGISTERED, null)
            }

            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                if (attempt != generation) return
                listener = null
                fail("mDNS 注册失败 errorCode=$errorCode")
                scheduleRetry(attempt)
            }

            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {
                Log.i(TAG, "mDNS 已注销: ${serviceInfo.serviceName}")
            }

            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                Log.w(TAG, "mDNS 注销失败 errorCode=$errorCode")
                onState(DiscoveryState.UNREGISTER_FAILED, "mDNS 注销失败 errorCode=$errorCode")
            }
        }
        listener = registration
        runCatching { manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, registration) }
            .onFailure {
                listener = null
                fail("mDNS 注册异常: ${it.message}")
                scheduleRetry(attempt)
            }
    }

    private fun fail(reason: String) {
        Log.w(TAG, reason)
        onState(DiscoveryState.REGISTER_FAILED, reason)
    }

    /** 失败后只重试一次；身份再次变化（generation 递增）时重置。 */
    private fun scheduleRetry(attempt: Int) {
        if (retryScheduled) return
        retryScheduled = true
        handler.postDelayed({
            if (attempt != generation || pending == null) return@postDelayed
            Log.i(TAG, "mDNS 注册重试")
            registerNow(managerProvider(appContext))
        }, retryDelayMs)
    }

    /**
     * 注销：成功才清引用。注册尚未进入 `NsdManager` 待注销表时 `unregisterService` 会抛异常，
     * 此时保留 listener 并延迟重试一次；迟到的注册成功也会在 `onServiceRegistered` 里自行撤销，
     * 避免「开启后立即关闭」留下无法回收的 `_aiou._tcp` 广播。
     */
    private fun unregisterNow(manager: NsdRegistrationHost) {
        val current = listener ?: return
        unregisterListener(manager, current)
    }

    private fun unregisterListener(manager: NsdRegistrationHost, target: NsdManager.RegistrationListener) {
        val outcome = runCatching { manager.unregisterService(target) }
        if (outcome.isFailure) {
            val reason = outcome.exceptionOrNull()?.message
            Log.w(TAG, "mDNS 注销异常，保留引用待重试: $reason")
            onState(DiscoveryState.UNREGISTER_FAILED, "mDNS 注销异常：$reason")
            scheduleUnregisterRetry(manager, target)
            return
        }
        if (listener === target) listener = null
    }

    /** 注销失败只对同一个 listener 重试一次（重试再失败即停），避免持续失败时成环。 */
    private fun scheduleUnregisterRetry(manager: NsdRegistrationHost, target: NsdManager.RegistrationListener) {
        if (unregisterRetryTarget === target) return
        unregisterRetryTarget = target
        handler.postDelayed({
            Log.i(TAG, "mDNS 注销重试")
            unregisterListener(manager, target)
        }, retryDelayMs)
    }

    companion object {
        const val TAG = "AiOuLanDiscovery"
        const val REGISTRATION_RETRY_DELAY_MS = 3_000L
    }
}

/** 控制传输通道 → mDNS `link` TXT 值。 */
internal fun peripheralLinkOf(snapshot: com.aiou.agent.agent.PeripheralStatusSnapshot): String =

    when (snapshot.transport) {
        com.aiou.agent.bridge.ControlTransport.USB_CDC -> LanDiscoveryTxt.LINK_USB_CDC
        com.aiou.agent.bridge.ControlTransport.BLE_GATT -> LanDiscoveryTxt.LINK_BLE_GATT
        com.aiou.agent.bridge.ControlTransport.NONE -> LanDiscoveryTxt.LINK_NONE
    }

/**
 * 外设标识：已连时优先板广播名、其次 MAC；未连但已绑定板时回退已绑板标识；都没有为 `none`。
 * 纯函数，绑定候选由调用方提供，便于 JVM 单测覆盖三态。
 */
internal fun peripheralIdentityOf(
    snapshot: com.aiou.agent.agent.PeripheralStatusSnapshot,
    bondedFallback: () -> String? = { null },
): String {
    val connected = snapshot.deviceName.takeIf { it.isNotBlank() }
        ?: snapshot.deviceAddress.takeIf { it.isNotBlank() }
    if (snapshot.connected && connected != null) return connected
    return bondedFallback()?.takeIf { it.isNotBlank() } ?: LanDiscoveryTxt.PERIPHERAL_NONE
}

/**
 * mDNS 生命周期协调器：`start` / `refresh` / `stop` 共用同一把锁，刷新与停止严格串行。
 *
 * - 停止时先置 `stopped` 再注销，之后任何已排队/已发射的刷新都会看到该标志并直接返回，
 *   不会在 `stop()` 之后把服务重新注册回来（关闭开关后仍在局域网广播是 AC-0002 的硬缺陷）。
 * - 重新开启总是新建 publisher，旧 publisher 已在锁内注销并丢弃，不会残留第二个注册。
 * - 收集协程随 scope 一起取消；`stopped` 标志与共享锁保证取消期间的迟到发射无副作用。
 */
internal class DiscoveryController(
    private val publisherFactory: (Context) -> LanDiscoveryPublisher,
    private val identityProvider: (com.aiou.agent.agent.LocalAgentStore) -> DiscoveryIdentity?,
    private val peripheralStates: kotlinx.coroutines.flow.Flow<com.aiou.agent.agent.PeripheralStatusSnapshot>,
    private val scopeFactory: () -> CoroutineScope = {
        CoroutineScope(SupervisorJob() + Dispatchers.Default)
    },
) {
    private val lock = Any()
    private var publisher: LanDiscoveryPublisher? = null
    private var scope: CoroutineScope? = null
    private var job: Job? = null
    private var stopped = true

    @Volatile
    var state: DiscoveryState = DiscoveryState.IDLE
        private set

    /** 最近一次注册失败/注销失败的诊断文本，供设置页展示。 */
    @Volatile
    var stateDetail: String? = null
        private set

    fun onRegistryState(state: DiscoveryState, detail: String?) {
        this.state = state
        this.stateDetail = detail
    }

    fun start(context: Context, store: com.aiou.agent.agent.LocalAgentStore) {
        synchronized(lock) {
            val identity = identityProvider(store)
            if (identity == null) {
                stopLocked()
                return
            }
            stopped = false
            val current = publisher ?: publisherFactory(context.applicationContext).also { publisher = it }
            current.sync(identity)
            if (job == null) {
                val activeScope = scope ?: scopeFactory().also { scope = it }
                job = activeScope.launch {
                    peripheralStates.collect { refresh(store) }
                }
            }
        }
    }

    fun refresh(store: com.aiou.agent.agent.LocalAgentStore) {
        synchronized(lock) {
            if (stopped) return
            val current = publisher ?: return
            val identity = identityProvider(store)
            if (identity == null) {
                stopLocked()
                return
            }
            current.sync(identity)
        }
    }

    fun stop() = synchronized(lock) { stopLocked() }

    fun isPublished(): Boolean = synchronized(lock) { publisher?.isPublished() == true }

    private fun stopLocked() {
        stopped = true
        job?.cancel()
        job = null
        scope?.cancel()
        scope = null
        publisher?.stop()
        publisher = null
    }
}
