package com.cloudmusic.md3.core.ncm.client

import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.ncm.NcmException
import com.cloudmusic.md3.core.ncm.crypto.NcmCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Direct NetEase Cloud Music EAPI/Web HTTP transport layer.
 * Zero third-party servers: encrypts locally via [NcmCrypto] and talks directly to official endpoints.
 */
class NcmHttpClient(
    val sessionStore: SessionStore,
    private val okHttpClient: OkHttpClient = defaultOkHttpClient()
) {
    internal val httpClient: OkHttpClient get() = okHttpClient
    private val log = CloudLogger.tagged("ncm-api:http")

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    /**
     * Executes an encrypted `/eapi/...` POST request against `interface.music.163.com`.
     *
     * @param apiPath Internal API path starting with `/api/...`, e.g. `/api/v3/discovery/recommend/songs`
     * @param params Business payload fields
     * @param checkBusinessCode When true, throws [NcmException] if `code != 200`
     */
    suspend fun postEapi(
        apiPath: String,
        params: Map<String, JsonElement> = emptyMap(),
        checkBusinessCode: Boolean = true
    ): JsonObject = withContext(Dispatchers.IO) {
        val eapiPath = apiPath.replaceFirst("/api/", "/eapi/")
        val url = "$INTERFACE_HOST$eapiPath"
        val cookies = sessionStore.getCookies()
        val deviceId = sessionStore.getOrCreateDeviceId()
        val nowMs = System.currentTimeMillis().toString()
        val requestId = "${nowMs}_${Random.nextInt(1000, 9999)}"

        val headerJson = buildJsonObject {
            put("os", JsonPrimitive("pc"))
            put("appver", JsonPrimitive(APP_VERSION))
            put("osver", JsonPrimitive(OS_VERSION))
            put("channel", JsonPrimitive("netease"))
            put("deviceId", JsonPrimitive(deviceId))
            put("requestId", JsonPrimitive(requestId))
            cookies["MUSIC_U"]?.let { put("MUSIC_U", JsonPrimitive(it)) }
            cookies["__csrf"]?.let { put("__csrf", JsonPrimitive(it)) }
        }

        val fullPayload = buildJsonObject {
            params.forEach { (k, v) -> put(k, v) }
            put("header", JsonPrimitive(headerJson.toString()))
            put("e_r", JsonPrimitive(false))
        }

        val encryptedParams = NcmCrypto.encryptEapi(apiPath, fullPayload.toString())
        val formBody = FormBody.Builder()
            .add("params", encryptedParams)
            .build()

        val cookieHeader = buildCookieHeader(cookies)
        val request = Request.Builder()
            .url(url)
            .post(formBody)
            .header("User-Agent", EAPI_USER_AGENT)
            .header("Referer", WEB_HOST)
            .header("Accept", "*/*")
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .apply {
                if (cookieHeader.isNotBlank()) header("Cookie", cookieHeader)
            }
            .build()

        val startNs = System.nanoTime()
        log.d("--> EAPI $apiPath")
        okHttpClient.newCall(request).execute().use { response ->
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000
            captureSetCookies(response.headers("Set-Cookie"))
            val bodyText = response.body?.string().orEmpty()

            if (!response.isSuccessful) {
                log.e("<-- EAPI $apiPath HTTP ${response.code} (${elapsedMs}ms)")
                throw NcmException.HttpError(response.code, bodyText.take(200))
            }

            val root = try {
                json.parseToJsonElement(bodyText).jsonObject
            } catch (t: Throwable) {
                log.e("<-- EAPI $apiPath decode error (${elapsedMs}ms)", t)
                throw NcmException.DecodeError(t.message ?: "invalid JSON", t)
            }

            val code = root["code"]?.jsonPrimitive?.intOrNull ?: 200
            val message = root["message"]?.jsonPrimitive?.content
                ?: root["msg"]?.jsonPrimitive?.content

            log.d("<-- EAPI $apiPath code=$code (${elapsedMs}ms)")

            if (checkBusinessCode && code != 200) {
                when (code) {
                    301, 302 -> throw NcmException.LoginRequired(message ?: "请先登录网易云音乐账号")
                    -460, -462, 405 -> throw NcmException.RiskControlError(code, message)
                    else -> throw NcmException.BusinessError(code, message)
                }
            }
            root
        }
    }

    /**
     * Imports a user-supplied Cookie string (either raw `MUSIC_U` token or `k=v; k2=v2`).
     */
    fun importRawCookie(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return
        val parsed = LinkedHashMap<String, String>()
        if (!trimmed.contains('=')) {
            parsed["MUSIC_U"] = trimmed
        } else {
            trimmed.split(';').forEach { part ->
                val idx = part.indexOf('=')
                if (idx > 0) {
                    val key = part.substring(0, idx).trim()
                    val value = part.substring(idx + 1).trim()
                    if (key.isNotEmpty() && value.isNotEmpty()) {
                        parsed[key] = value
                    }
                }
            }
        }
        if (parsed.isNotEmpty()) {
            sessionStore.putCookies(parsed)
            log.i("Imported ${parsed.size} cookie entries (has MUSIC_U=${parsed.containsKey("MUSIC_U")})")
        }
    }

    private fun captureSetCookies(headers: List<String>) {
        if (headers.isEmpty()) return
        val updates = LinkedHashMap<String, String>()
        for (raw in headers) {
            val pair = raw.substringBefore(';').trim()
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val name = pair.substring(0, idx).trim()
                val value = pair.substring(idx + 1).trim()
                if (name.isNotEmpty()) {
                    updates[name] = value
                }
            }
        }
        if (updates.isNotEmpty()) {
            sessionStore.putCookies(updates)
        }
    }

    private fun buildCookieHeader(cookies: Map<String, String>): String {
        val merged = LinkedHashMap<String, String>()
        merged["os"] = "pc"
        merged["appver"] = APP_VERSION
        merged["osver"] = OS_VERSION
        merged.putAll(cookies)
        return merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    companion object {
        const val WEB_HOST = "https://music.163.com"
        const val INTERFACE_HOST = "https://interface.music.163.com"
        private const val APP_VERSION = "3.1.17.204416"
        private const val OS_VERSION = "Microsoft-Windows-10-Professional-build-19045-64bit"
        private const val EAPI_USER_AGENT = "NeteaseMusic/$APP_VERSION (Windows 10; zh_CN)"

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
