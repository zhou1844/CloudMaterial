package com.cloudmusic.md3.core.ncm

sealed class NcmException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class HttpError(val statusCode: Int, bodySnippet: String? = null) :
        NcmException("网络请求失败 (HTTP $statusCode)${bodySnippet?.let { ": $it" } ?: ""}")

    class BusinessError(val code: Int, val serverMessage: String?) :
        NcmException(serverMessage?.takeIf { it.isNotBlank() } ?: "接口返回异常 (code=$code)")

    class LoginRequired(message: String = "当前操作需要登录网易云音乐账号") :
        NcmException(message)

    class RiskControlError(val code: Int, serverMessage: String?) :
        NcmException(serverMessage?.takeIf { it.isNotBlank() } ?: "触发风控限制 (code=$code)，请稍后重试或重新扫码登录")

    class DecodeError(message: String, cause: Throwable? = null) :
        NcmException("响应数据解析失败: $message", cause)
}
