package com.aiou.agent.voice

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.aiou.agent.agent.HardStopController
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineParaformerModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

internal data class AsrModelAssets(val model: File, val tokens: File)

internal data class AsrAssetStatus(val ready: Boolean, val detail: String? = null)

internal class AsrAssetException(
    val error: AsrError,
    message: String,
) : Exception(message)

internal interface AsrAssetProvider {
    fun ensureReady(): AsrModelAssets
    fun status(): AsrAssetStatus
}

internal interface OfflineRecognizerHandle {
    fun recognize(samples: FloatArray): String
    fun release()
}

internal fun interface OfflineRecognizerFactory {
    fun create(assets: AsrModelAssets): OfflineRecognizerHandle
}

/** 从 APK assets 解压并校验 Paraformer 模型到应用私有目录；同一资产版本只解压一次。 */
internal class ApkAsrAssetProvider(private val context: Context) : AsrAssetProvider {
    override fun status(): AsrAssetStatus {
        val names = runCatching { context.assets.list(ASSET_DIR)?.toSet().orEmpty() }.getOrDefault(emptySet())
        val missing = listOf(MODEL_FILE, TOKENS_FILE).filterNot { it in names }
        return if (missing.isEmpty()) {
            AsrAssetStatus(ready = true)
        } else {
            AsrAssetStatus(
                ready = false,
                detail = "内置离线语音模型资产缺失：${missing.joinToString { "$ASSET_DIR/$it" }}",
            )
        }
    }

    override fun ensureReady(): AsrModelAssets {
        val dir = File(context.filesDir, "asr/$ASSET_VERSION").apply { mkdirs() }
        val model = File(dir, MODEL_FILE)
        val tokens = File(dir, TOKENS_FILE)
        val marker = File(dir, MARKER_FILE)
        if (model.isFile && tokens.isFile && marker.isFile) {
            return AsrModelAssets(model, tokens)
        }
        copyAsset(MODEL_ASSET, model, modelSha256)
        copyAsset(TOKENS_ASSET, tokens, tokensSha256)
        marker.writeText(ASSET_VERSION)
        return AsrModelAssets(model, tokens)
    }

    private fun copyAsset(assetName: String, target: File, expectedSha256: String) {
        val part = File(target.parentFile, "${target.name}.part")
        try {
            context.assets.open(assetName).use { input ->
                val digest = MessageDigest.getInstance("SHA-256")
                part.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                    }
                }
                val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xFF) }
                if (!actual.equals(expectedSha256, ignoreCase = true)) {
                    throw AsrAssetException(
                        AsrError.ASSET_CHECKSUM,
                        "内置离线语音资产 $assetName SHA-256 不匹配：$actual",
                    )
                }
            }
            if (target.exists() && !target.delete()) {
                throw AsrAssetException(AsrError.MISSING_ASSETS, "无法替换旧离线语音资产 ${target.name}")
            }
            if (!part.renameTo(target)) {
                throw AsrAssetException(AsrError.MISSING_ASSETS, "无法落盘离线语音资产 ${target.name}")
            }
        } catch (error: AsrAssetException) {
            part.delete()
            throw error
        } catch (error: Exception) {
            part.delete()
            throw AsrAssetException(
                AsrError.MISSING_ASSETS,
                "读取内置离线语音资产 $assetName 失败：${error.message ?: error.javaClass.simpleName}",
            )
        }
    }

    companion object {
        const val ASSET_VERSION = "paraformer-zh-small-int8-2024-03-09-v1"
        const val ASSET_DIR = "asr"
        const val MODEL_ASSET = "asr/model.int8.onnx"
        const val TOKENS_ASSET = "asr/tokens.txt"
        const val MODEL_FILE = "model.int8.onnx"
        const val TOKENS_FILE = "tokens.txt"
        const val MARKER_FILE = ".ready"
        const val modelSha256 = "3ef6c19369b912f7caf3cef8e545c5ccd1a33d9d7ec792a46668dc41c4b229ec"
        const val tokensSha256 = "4b2d964e18b9cf139b473003b6698fb2ed9a2a5ec55b93daa677b28f578897aa"
    }
}

/** sherpa-onnx v2.0.3 的 Paraformer 文件路径实现；仅在 android 运行时加载 JNI。 */
internal class SherpaOfflineRecognizerFactory : OfflineRecognizerFactory {
    override fun create(assets: AsrModelAssets): OfflineRecognizerHandle {
        val recognizer = OfflineRecognizer(
            assetManager = null,
            config = OfflineRecognizerConfig(
                featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = FEATURE_DIM),
                modelConfig = OfflineModelConfig(
                    paraformer = OfflineParaformerModelConfig(model = assets.model.absolutePath),
                    tokens = assets.tokens.absolutePath,
                    numThreads = 2,
                    debug = false,
                ),
            ),
        )
        return object : OfflineRecognizerHandle {
            override fun recognize(samples: FloatArray): String {
                val stream = recognizer.createStream()
                return try {
                    stream.acceptWaveform(samples, SAMPLE_RATE)
                    recognizer.decode(stream)
                    recognizer.getResult(stream).text
                } finally {
                    stream.release()
                }
            }

            override fun release() = recognizer.release()
        }
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        const val FEATURE_DIM = 80
    }
}

/** 端侧离线识别器：按需懒加载、FLAG_START 预热、空闲超时释放、硬急停取消。 */
internal class OfflineAsrEngine(
    private val assetProvider: AsrAssetProvider,
    private val factory: OfflineRecognizerFactory = SherpaOfflineRecognizerFactory(),
    private val idleReleaseMs: Long = DEFAULT_IDLE_RELEASE_MS,
    private val clock: () -> Long = { SystemClock.elapsedRealtime() },
    private val preloadExecutor: java.util.concurrent.ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "aiou-asr-preload").apply { isDaemon = true }
    },
    private val releaseScheduler: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "aiou-asr-release").apply { isDaemon = true }
    },
) {
    private val lock = Any()
    private val loadLock = Any()
    private val nativeLock = ReentrantLock()
    private val idleGeneration = AtomicLong()

    @Volatile
    private var handle: OfflineRecognizerHandle? = null

    @Volatile
    private var preloadFuture: Future<*>? = null

    @Volatile
    private var inFlight = false

    @Volatile
    private var lastUseAt = 0L

    private var shutdown = false

    /** 收到语音流开始帧时后台预热；已加载或正在加载时不重复提交。 */
    fun preloadAsync() {
        var alreadyLoaded = false
        synchronized(lock) {
            if (shutdown) return
            if (handle != null) {
                alreadyLoaded = true
            } else {
                val running = preloadFuture
                if (running != null && !running.isDone) return
                preloadFuture = preloadExecutor.submit {
                    runCatching { ensureLoaded() }
                        .onSuccess { scheduleIdleRelease() }
                        .onFailure { Log.w(TAG, "preload failed: ${it.message ?: it.javaClass.simpleName}") }
                }
            }
        }
        if (alreadyLoaded) {
            // 新一轮收音复用已加载模型时也要把空闲释放计时推后，避免在收音中释放。
            lastUseAt = clock()
            scheduleIdleRelease()
        }
    }

    fun transcribe(pcm16le: ByteArray, stop: HardStopController? = null): AsrResult {
        if (pcm16le.isEmpty()) return AsrResult.Failure(AsrError.EMPTY_AUDIO, "空音频")
        if (stop?.isStopped() == true) return AsrResult.Failure(AsrError.CANCELLED, "已取消")
        awaitPreload(stop)
        if (stop?.isStopped() == true) return AsrResult.Failure(AsrError.CANCELLED, "已取消")
        lastUseAt = clock()
        return try {
            val text = nativeLock.withLock {
                val active = ensureLoaded()
                if (stop?.isStopped() == true) {
                    return AsrResult.Failure(AsrError.CANCELLED, "已取消")
                }
                inFlight = true
                try {
                    active.recognize(pcm16leToFloat(pcm16le))
                } finally {
                    inFlight = false
                }
            }.trim()
            if (text.isEmpty()) AsrResult.Failure(AsrError.EMPTY_TEXT) else AsrResult.Success(text)
        } catch (error: AsrAssetException) {
            AsrResult.Failure(error.error, error.message)
        } catch (error: Throwable) {
            releaseHandle()
            AsrResult.Failure(
                AsrError.LOAD_FAILED,
                "离线语音推理失败：${error.message ?: error.javaClass.simpleName}",
            )
        } finally {
            scheduleIdleRelease()
        }
    }

    fun isLoaded(): Boolean = handle != null

    fun shutdown() {
        synchronized(lock) { shutdown = true }
        releaseHandle()
        preloadExecutor.shutdownNow()
        releaseScheduler.shutdownNow()
    }

    private fun awaitPreload(stop: HardStopController?) {
        val pending = synchronized(lock) { preloadFuture } ?: return
        val deadline = System.currentTimeMillis() + PRELOAD_WAIT_SECONDS * 1000
        while (!pending.isDone && System.currentTimeMillis() < deadline) {
            if (stop?.isStopped() == true) return
            runCatching { pending.get(50, TimeUnit.MILLISECONDS) }
        }
    }

    private fun ensureLoaded(): OfflineRecognizerHandle {
        synchronized(lock) {
            handle?.let { return it }
            check(!shutdown) { "offline ASR engine shutdown" }
        }
        synchronized(loadLock) {
            synchronized(lock) { handle?.let { return it } }
            val created = factory.create(assetProvider.ensureReady())
            val published = synchronized(lock) {
                if (shutdown) {
                    false
                } else {
                    handle = created
                    preloadFuture = null
                    lastUseAt = clock()
                    true
                }
            }
            if (!published) {
                // shutdown 与 factory.create 并发时，调度器已关闭；必须立即释放刚创建的原生句柄。
                runCatching { created.release() }
                throw IllegalStateException("offline ASR engine shutdown")
            }
            Log.i(TAG, "offline paraformer model loaded")
            return created
        }
    }

    private fun scheduleIdleRelease() {
        if (idleReleaseMs <= 0L) return
        val generation = idleGeneration.incrementAndGet()
        val delay = idleReleaseMs
        runCatching {
            releaseScheduler.schedule({
                val shouldRelease = synchronized(lock) {
                    !inFlight && idleGeneration.get() == generation && handle != null &&
                        clock() - lastUseAt >= delay
                }
                if (shouldRelease) {
                    Log.i(TAG, "offline paraformer model released after idle")
                    releaseHandle()
                }
            }, delay, TimeUnit.MILLISECONDS)
        }.onFailure {
            Log.w(TAG, "schedule idle release failed: ${it.message ?: it.javaClass.simpleName}")
        }
    }

    private fun releaseHandle() {
        nativeLock.withLock {
            val current = synchronized(lock) {
                idleGeneration.incrementAndGet()
                handle.also { handle = null }
            }
            runCatching { current?.release() }
                .onFailure { Log.w(TAG, "release failed: ${it.message ?: it.javaClass.simpleName}") }
        }
    }

    companion object {
        private const val TAG = "AiOuOfflineAsr"
        private const val PRELOAD_WAIT_SECONDS = 30L
        const val DEFAULT_IDLE_RELEASE_MS = 60_000L

        /** 16-bit little-endian PCM 转 [-1,1] 浮点样本。 */
        internal fun pcm16leToFloat(pcm16le: ByteArray): FloatArray {
            val count = pcm16le.size / 2
            val samples = FloatArray(count)
            for (i in 0 until count) {
                val lo = pcm16le[i * 2].toInt() and 0xFF
                val hi = pcm16le[i * 2 + 1].toInt() shl 8
                samples[i] = ((hi or lo).toShort()).toFloat() / 32768.0f
            }
            return samples
        }
    }
}
