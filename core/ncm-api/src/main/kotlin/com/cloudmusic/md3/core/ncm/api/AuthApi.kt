package com.cloudmusic.md3.core.ncm.api

import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.ncm.NcmException
import com.cloudmusic.md3.core.ncm.client.NcmHttpClient
import kotlinx.serialization.json.JsonPrimitive

enum class QrLoginStatus {
    EXPIRED,      // 800
    WAITING,      // 801
    CONFIRMING,   // 802
    SUCCESS,      // 803
    UNKNOWN
}

data class QrPollResult(
    val status: QrLoginStatus,
    val message: String,
    val nickname: String? = null,
    val avatarUrl: String? = null
)

class AuthApi(private val client: NcmHttpClient) {
    private val log = CloudLogger.tagged("ncm-api:auth")

    /** 扫码登录第 1 步：获取 unikey */
    suspend fun createQrKey(): String {
        val root = client.postEapi(
            apiPath = "/api/login/qrcode/unikey",
            params = mapOf("type" to JsonPrimitive(3))
        )
        val key = root.str("unikey") ?: throw NcmException.DecodeError("missing unikey")
        log.i("QR unikey generated")
        return key
    }

    /** 扫码登录第 2 步：拼接二维码链接 */
    fun buildQrLoginUrl(unikey: String): String =
        "${NcmHttpClient.WEB_HOST}/login?codekey=$unikey"

    /** 扫码登录第 3 步：轮询扫码状态 */
    suspend fun pollQrStatus(unikey: String): QrPollResult {
        val root = client.postEapi(
            apiPath = "/api/login/qrcode/client/login",
            params = mapOf(
                "key" to JsonPrimitive(unikey),
                "type" to JsonPrimitive(3)
            ),
            checkBusinessCode = false
        )
        val code = root.int("code") ?: -1
        val msg = root.str("message").orEmpty()
        val status = when (code) {
            800 -> QrLoginStatus.EXPIRED
            801 -> QrLoginStatus.WAITING
            802 -> QrLoginStatus.CONFIRMING
            803 -> QrLoginStatus.SUCCESS
            else -> QrLoginStatus.UNKNOWN
        }
        if (status == QrLoginStatus.SUCCESS) {
            log.i("QR login succeeded; session cookie captured")
        }
        return QrPollResult(
            status = status,
            message = msg,
            nickname = root.str("nickname"),
            avatarUrl = normalizeHttps(root.str("avatarUrl"))
        )
    }

    /** 发送手机短信验证码 */
    suspend fun sendSmsCaptcha(phone: String, countryCode: String = "86") {
        client.postEapi(
            apiPath = "/api/sms/captcha/sent",
            params = mapOf(
                "cellphone" to JsonPrimitive(phone),
                "ctcode" to JsonPrimitive(countryCode)
            )
        )
        log.i("SMS captcha requested")
    }

    /** 手机号+验证码登录 */
    suspend fun loginByPhoneCaptcha(phone: String, captcha: String, countryCode: String = "86") {
        client.postEapi(
            apiPath = "/api/w/login/cellphone",
            params = mapOf(
                "phone" to JsonPrimitive(phone),
                "captcha" to JsonPrimitive(captcha),
                "countrycode" to JsonPrimitive(countryCode),
                "remember" to JsonPrimitive("true"),
                "type" to JsonPrimitive(1)
            )
        )
        log.i("Phone captcha login succeeded")
    }

    /** 导入 Cookie / MUSIC_U 并校验会话 */
    fun importCookie(rawCookie: String) {
        client.importRawCookie(rawCookie)
    }

    /** 刷新当前登录态 */
    suspend fun refreshSession(): Boolean {
        return runCatching {
            client.postEapi("/api/login/token/refresh")
            log.i("Session refreshed")
            true
        }.getOrElse {
            log.w("Session refresh failed: ${it.message}")
            false
        }
    }

    /** 退出登录并清除本地会话 */
    suspend fun logout() {
        runCatching { client.postEapi("/api/logout") }
        client.sessionStore.clearCookies()
        log.i("Logged out and cleared local session")
    }
}
