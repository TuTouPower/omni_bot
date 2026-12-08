package com.aiou.agent.voice

import android.util.Log
import com.aiou.agent.agent.AgentConfig
import com.aiou.agent.agent.HardStopController
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONException
import org.json.JSONObject

internal enum class AsrError { MISSING_CONFIG, HTTP_ERROR, TIMEOUT, EMPTY_TEXT, TRANSPORT_ERROR }

internal sealed class AsrResult {
    data class Success(val text: String) : AsrResult()
    data class Failure(val error: AsrError, val detail: String? = null) : AsrResult()
}

internal data class AsrConfig(
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    val language: String? = null,
    val timeoutMs: Long = 30_000L
) {
    fun validationError(): AsrError? = when {
        baseUrl.isBlank() || apiKey.isBlank() || model.isBlank() -> AsrError.MISSING_CONFIG
        else -> null
    }

    fun endpoint(): String = AgentConfig.endpoint(baseUrl, "/v1/audio/transcriptions")
}

internal class AsrClient(
    private val config: AsrConfig,
    private val client: OkHttpClient = defaultHttpClient(config.timeoutMs),
    private val stop: HardStopController? = null,
) {
    fun transcribe(wav: ByteArray): AsrResult {
        config.validationError()?.let { return AsrResult.Failure(it) }
        if (wav.isEmpty()) return AsrResult.Failure(AsrError.EMPTY_TEXT, "空音频")
        if (stop?.isStopped() == true) return AsrResult.Failure(AsrError.TRANSPORT_ERROR, "已取消")

        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("model", config.model)
            .apply {
                config.language?.takeIf { it.isNotBlank() }?.let { addFormDataPart("language", it) }
            }
            .addFormDataPart("file", "voice.wav", wav.toRequestBody("audio/wav".toMediaType()))
            .build()
        val request = Request.Builder()
            .url(config.endpoint())
            .header("Authorization", "Bearer ${config.apiKey}")
            .post(form)
            .build()

        val call = client.newCall(request)
        val cancel = { call.cancel() }
        stop?.register(cancel)
        var rawBody = ""
        var statusCode = 0
        val host = request.url.host
        return try {
            call.execute().use { response ->
                statusCode = response.code
                rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val summary = extractHttpErrorSummary(rawBody)
                    val detail = if (summary.isBlank()) statusCode.toString() else "$statusCode $summary"
                    logWarn("ASR HTTP failed: code=$statusCode host=$host wavBytes=${wav.size} msg=$summary")
                    return AsrResult.Failure(AsrError.HTTP_ERROR, detail)
                }
                val text = JSONObject(rawBody).optString("text").trim()
                if (text.isEmpty()) AsrResult.Failure(AsrError.EMPTY_TEXT) else AsrResult.Success(text)
            }
        } catch (e: SocketTimeoutException) {
            logWarn("ASR timeout: host=$host wavBytes=${wav.size} msg=${sanitizeErrorText(e.message.orEmpty())}")
            AsrResult.Failure(AsrError.TIMEOUT)
        } catch (e: IOException) {
            logWarn("ASR IO error: host=$host wavBytes=${wav.size} msg=${sanitizeErrorText(e.message.orEmpty())}")
            AsrResult.Failure(AsrError.TRANSPORT_ERROR, e.message)
        } catch (_: JSONException) {
            val snippet = sanitizeErrorText(rawBody)
            logWarn("ASR invalid JSON: code=$statusCode host=$host wavBytes=${wav.size} body=$snippet")
            val detail = if (snippet.isBlank()) "响应不是合法 JSON" else "响应不是合法 JSON：$snippet"
            AsrResult.Failure(AsrError.HTTP_ERROR, detail)
        } finally {
            stop?.unregister(cancel)
        }
    }

    private fun logWarn(message: String) {
        runCatching { Log.w(TAG, message) }
    }

    private fun extractHttpErrorSummary(rawBody: String): String {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty() || trimmed == "{}") return ""
        val extracted = runCatching {
            val obj = JSONObject(trimmed)
            val nested = obj.optJSONObject("error")?.optString("message").orEmpty().trim()
            nested.ifEmpty { obj.optString("message").trim() }
                .ifEmpty { obj.optString("error").trim() }
        }.getOrDefault("")
        return sanitizeErrorText(extracted.ifEmpty { trimmed })
    }

    private fun sanitizeErrorText(raw: String): String {
        val singleLine = raw.replace(Regex("\\s+"), " ").trim()
        if (singleLine.isEmpty()) return ""
        val redacted = SECRET_TOKEN_REGEX.replace(singleLine, "[REDACTED]")
        return if (redacted.length > MAX_ERROR_SNIPPET_CHARS) {
            redacted.take(MAX_ERROR_SNIPPET_CHARS) + "…"
        } else {
            redacted
        }
    }

    companion object {
        private const val TAG = "AiOuAsrClient"
        private const val MAX_ERROR_SNIPPET_CHARS = 120
        private val SECRET_TOKEN_REGEX = Regex("(?i)\\b(?:Bearer\\s+)?(?:(?:sk|rk|pk)-[A-Za-z0-9_\\-]{4,}|gsk_[A-Za-z0-9_\\-]{4,})")

        fun defaultHttpClient(timeoutMs: Long = 30_000L): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(minOf(timeoutMs, 15_000L), TimeUnit.MILLISECONDS)
            .writeTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .build()
    }
}
