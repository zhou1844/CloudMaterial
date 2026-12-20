package com.cloudmusic.md3.core.ncm.client

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.SecureRandom
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

/** 会话 Cookie 与设备 ID 持久化接口 */
interface SessionStore {
    fun getCookies(): Map<String, String>
    fun putCookies(updates: Map<String, String>)
    fun replaceCookies(newCookies: Map<String, String>) {
        clearCookies()
        if (newCookies.isNotEmpty()) putCookies(newCookies)
    }
    fun clearCookies()
    fun getOrCreateDeviceId(): String
    fun getSavedAccountsJson(): String? = null
    fun putSavedAccountsJson(raw: String) {}
    val isLoggedIn: Boolean get() = !getCookies()["MUSIC_U"].isNullOrBlank()
}

class InMemorySessionStore : SessionStore {
    private val lock = ReentrantReadWriteLock()
    private val cookies = LinkedHashMap<String, String>()
    private var deviceId: String? = null

    override fun getCookies(): Map<String, String> = lock.read { cookies.toMap() }

    override fun putCookies(updates: Map<String, String>) = lock.write {
        updates.forEach { (k, v) ->
            if (v.isBlank()) cookies.remove(k) else cookies[k] = v
        }
    }

    override fun clearCookies() = lock.write { cookies.clear() }

    override fun getOrCreateDeviceId(): String = lock.write {
        deviceId ?: generateDeviceId().also { deviceId = it }
    }

    companion object {
        private val HEX = "0123456789ABCDEF".toCharArray()
        private val random = SecureRandom()

        fun generateDeviceId(): String {
            val chars = CharArray(52) { HEX[random.nextInt(HEX.size)] }
            return String(chars)
        }
    }
}

class FileSessionStore(
    private val directory: File
) : SessionStore {
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = ReentrantReadWriteLock()
    private val cookieFile = File(directory, "ncm_session_cookies.json")
    private val deviceFile = File(directory, "ncm_device_id.txt")
    private val cookies = LinkedHashMap<String, String>()
    private var deviceId: String? = null

    init {
        if (!directory.exists()) directory.mkdirs()
        loadInitialState()
    }

    private fun loadInitialState() {
        if (cookieFile.exists()) {
            runCatching {
                val loaded = json.decodeFromString<Map<String, String>>(cookieFile.readText())
                cookies.putAll(loaded)
            }
        }
        if (deviceFile.exists()) {
            val stored = deviceFile.readText().trim()
            if (stored.length == 52 && stored.all { it in '0'..'9' || it in 'A'..'F' || it in 'a'..'f' }) {
                deviceId = stored.uppercase()
            }
        }
    }

    override fun getCookies(): Map<String, String> = lock.read { cookies.toMap() }

    override fun putCookies(updates: Map<String, String>) = lock.write {
        updates.forEach { (k, v) ->
            if (v.isBlank()) cookies.remove(k) else cookies[k] = v
        }
        persistCookiesLocked()
    }

    override fun clearCookies() = lock.write {
        cookies.clear()
        if (cookieFile.exists()) cookieFile.delete()
    }

    override fun getOrCreateDeviceId(): String = lock.write {
        deviceId ?: InMemorySessionStore.generateDeviceId().also { id ->
            deviceId = id
            runCatching { deviceFile.writeText(id) }
        }
    }

    private fun persistCookiesLocked() {
        runCatching {
            cookieFile.writeText(json.encodeToString(cookies.toMap()))
        }
    }
}
