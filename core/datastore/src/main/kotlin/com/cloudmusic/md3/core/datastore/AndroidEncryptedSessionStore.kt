package com.cloudmusic.md3.core.datastore

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.ncm.client.InMemorySessionStore
import com.cloudmusic.md3.core.ncm.client.SessionStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.locks.ReentrantReadWriteLock
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.concurrent.read
import kotlin.concurrent.write

/** 基于 Android Keystore 加密的会话与设备 ID 存储 */
@Singleton
class AndroidEncryptedSessionStore @Inject constructor(
    @ApplicationContext private val context: Context
) : SessionStore {
    private val log = CloudLogger.tagged("core:datastore:session")
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = ReentrantReadWriteLock()

    private val prefs: SharedPreferences by lazy { createPreferences() }
    private val cookieCache = LinkedHashMap<String, String>()
    private var deviceIdCache: String? = null

    init {
        loadFromPrefs()
    }

    private fun createPreferences(): SharedPreferences {
        return runCatching {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }.getOrElse { err ->
            log.w("EncryptedSharedPreferences unavailable, falling back to private prefs", err)
            context.getSharedPreferences("${PREFS_NAME}_fallback", Context.MODE_PRIVATE)
        }
    }

    private fun loadFromPrefs() {
        lock.write {
            val rawCookies = prefs.getString(KEY_COOKIES, null)
            if (!rawCookies.isNullOrBlank()) {
                runCatching {
                    cookieCache.putAll(json.decodeFromString<Map<String, String>>(rawCookies))
                }.onFailure { log.w("Failed decoding persisted cookies", it) }
            }
            val storedDeviceId = prefs.getString(KEY_DEVICE_ID, null)
            if (storedDeviceId != null && storedDeviceId.length == 52) {
                deviceIdCache = storedDeviceId
            }
            log.i("SessionStore initialized (loggedIn=${!cookieCache["MUSIC_U"].isNullOrBlank()})")
        }
    }

    override fun getCookies(): Map<String, String> = lock.read { cookieCache.toMap() }

    override fun putCookies(updates: Map<String, String>) = lock.write {
        updates.forEach { (k, v) ->
            if (v.isBlank()) cookieCache.remove(k) else cookieCache[k] = v
        }
        prefs.edit().putString(KEY_COOKIES, json.encodeToString(cookieCache.toMap())).apply()
    }

    override fun replaceCookies(newCookies: Map<String, String>) = lock.write {
        cookieCache.clear()
        newCookies.forEach { (k, v) ->
            if (v.isNotBlank()) cookieCache[k] = v
        }
        if (cookieCache.isEmpty()) {
            prefs.edit().remove(KEY_COOKIES).apply()
        } else {
            prefs.edit().putString(KEY_COOKIES, json.encodeToString(cookieCache.toMap())).apply()
        }
        log.i("Replaced active session cookies (loggedIn=${!cookieCache["MUSIC_U"].isNullOrBlank()})")
    }

    override fun clearCookies() = lock.write {
        cookieCache.clear()
        prefs.edit().remove(KEY_COOKIES).apply()
        log.i("Cleared persisted session cookies")
    }

    override fun getSavedAccountsJson(): String? = lock.read {
        prefs.getString(KEY_SAVED_ACCOUNTS, null)
    }

    override fun putSavedAccountsJson(raw: String) = lock.write {
        prefs.edit().putString(KEY_SAVED_ACCOUNTS, raw).apply()
    }

    override fun getOrCreateDeviceId(): String = lock.write {
        deviceIdCache ?: InMemorySessionStore.generateDeviceId().also { newId ->
            deviceIdCache = newId
            prefs.edit().putString(KEY_DEVICE_ID, newId).apply()
            log.d("Generated and persisted new deviceId")
        }
    }

    companion object {
        private const val PREFS_NAME = "cloudmusic_secure_session"
        private const val KEY_COOKIES = "cookies_json"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_SAVED_ACCOUNTS = "saved_accounts_json"
    }
}
