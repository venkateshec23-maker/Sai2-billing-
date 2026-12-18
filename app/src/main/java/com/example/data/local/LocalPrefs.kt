package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.DeviceSlot
import com.example.domain.Formatters
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.shopPrefsDataStore: DataStore<Preferences> by preferencesDataStore(name = "shree_sai_prefs")

data class DevicePrefsState(
    val deviceSlot: DeviceSlot = DeviceSlot.D1,
    val deviceConfigured: Boolean = false,
    val languageCode: String = "EN",
    val pinEnabled: Boolean = false,
    val pinSalt: String = "",
    val pinHash: String = "",
    val inactivityMinutes: Int = 5,
    val lastBackupMillis: Long = 0L,
    val darkTheme: Boolean = false
) {
    val isKannada: Boolean get() = languageCode == "KN"
}

class LocalPrefs(context: Context) {
    private val store = context.applicationContext.shopPrefsDataStore

    private object Keys {
        val DEVICE_SLOT = stringPreferencesKey("device_slot")
        val DEVICE_CONFIGURED = booleanPreferencesKey("device_configured")
        val LANGUAGE = stringPreferencesKey("language")
        val PIN_ENABLED = booleanPreferencesKey("pin_enabled")
        val PIN_SALT = stringPreferencesKey("pin_salt")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val INACTIVITY_MINUTES = intPreferencesKey("inactivity_minutes")
        val LAST_BACKUP_MILLIS = longPreferencesKey("last_backup_millis")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        fun counterKey(device: DeviceSlot, fy: String) = longPreferencesKey("inv_seq_${device.code}_$fy")
    }

    val state: Flow<DevicePrefsState> = store.data.map { p ->
        DevicePrefsState(
            deviceSlot = DeviceSlot.from(p[Keys.DEVICE_SLOT]),
            deviceConfigured = p[Keys.DEVICE_CONFIGURED] ?: false,
            languageCode = p[Keys.LANGUAGE] ?: "EN",
            pinEnabled = p[Keys.PIN_ENABLED] ?: false,
            pinSalt = p[Keys.PIN_SALT] ?: "",
            pinHash = p[Keys.PIN_HASH] ?: "",
            inactivityMinutes = (p[Keys.INACTIVITY_MINUTES] ?: 5).coerceIn(1, 60),
            lastBackupMillis = p[Keys.LAST_BACKUP_MILLIS] ?: 0L,
            darkTheme = p[Keys.DARK_THEME] ?: false
        )
    }

    suspend fun setDeviceSlot(slot: DeviceSlot, startingNextSeq: Long? = null, nowMillis: Long = System.currentTimeMillis()) {
        val fy = Formatters.financialYearCode(nowMillis)
        store.edit { p ->
            p[Keys.DEVICE_SLOT] = slot.code
            p[Keys.DEVICE_CONFIGURED] = true
            if (startingNextSeq != null && startingNextSeq >= 1L) {
                val key = Keys.counterKey(slot, fy)
                val current = p[key] ?: 0L
                val desiredPrev = (startingNextSeq - 1L).coerceAtLeast(0L)
                if (desiredPrev > current) {
                    p[key] = desiredPrev
                }
            }
        }
    }

    suspend fun setStartingCounter(slot: DeviceSlot, nextSeq: Long, nowMillis: Long = System.currentTimeMillis()) {
        if (nextSeq < 1L) return
        val fy = Formatters.financialYearCode(nowMillis)
        store.edit { p ->
            p[Keys.counterKey(slot, fy)] = nextSeq - 1L
        }
    }

    suspend fun getNextSequencePreview(slot: DeviceSlot, nowMillis: Long = System.currentTimeMillis()): Long {
        val fy = Formatters.financialYearCode(nowMillis)
        val p = store.data.first()
        return (p[Keys.counterKey(slot, fy)] ?: 0L) + 1L
    }

    /**
     * Atomically reserves the next monotonic invoice sequence for [slot] and [fy].
     * Accepts [knownMaxSeq] from local Room DB so counters never collide even after restore.
     */
    suspend fun nextInvoiceSequence(slot: DeviceSlot, fy: String, knownMaxSeq: Long): Long {
        var assigned = 1L
        store.edit { p ->
            val key = Keys.counterKey(slot, fy)
            val current = maxOf(p[key] ?: 0L, knownMaxSeq)
            assigned = current + 1L
            p[key] = assigned
        }
        return assigned
    }

    suspend fun setLanguage(code: String) {
        val norm = if (code.equals("KN", ignoreCase = true)) "KN" else "EN"
        store.edit { it[Keys.LANGUAGE] = norm }
    }

    suspend fun toggleLanguage() {
        store.edit {
            val cur = it[Keys.LANGUAGE] ?: "EN"
            it[Keys.LANGUAGE] = if (cur == "EN") "KN" else "EN"
        }
    }

    suspend fun savePin(saltHex: String, hashHex: String) {
        store.edit {
            it[Keys.PIN_ENABLED] = true
            it[Keys.PIN_SALT] = saltHex
            it[Keys.PIN_HASH] = hashHex
        }
    }

    suspend fun clearPin() {
        store.edit {
            it[Keys.PIN_ENABLED] = false
            it[Keys.PIN_SALT] = ""
            it[Keys.PIN_HASH] = ""
        }
    }

    suspend fun setInactivityMinutes(minutes: Int) {
        store.edit { it[Keys.INACTIVITY_MINUTES] = minutes.coerceIn(1, 60) }
    }

    suspend fun markBackupCompleted(nowMillis: Long = System.currentTimeMillis()) {
        store.edit { it[Keys.LAST_BACKUP_MILLIS] = nowMillis }
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        store.edit { it[Keys.DARK_THEME] = enabled }
    }
}
