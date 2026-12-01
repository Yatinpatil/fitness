package com.fittrack.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.coachKeyStore by preferencesDataStore(name = "coach_key")

/**
 * API keys for the coach, one per provider, kept apart from [AppSettings] so JSON backups and CSV exports never
 * include them. They are entered by the person at runtime and never compiled into the app.
 */
class CoachKeyStore(private val context: Context) {
    /** Anthropic keeps its original preference name so keys saved by earlier versions still work. */
    private fun prefKey(provider: String) = stringPreferencesKey(if (provider == "anthropic") "anthropic_api_key" else "api_key_$provider")

    fun apiKey(provider: String): Flow<String?> =
        context.coachKeyStore.data.map { it[prefKey(provider)]?.takeIf { k -> k.isNotBlank() } }

    suspend fun get(provider: String): String? = apiKey(provider).first()

    suspend fun set(provider: String, value: String?) {
        context.coachKeyStore.edit { prefs ->
            val v = value?.trim().orEmpty()
            if (v.isEmpty()) prefs.remove(prefKey(provider)) else prefs[prefKey(provider)] = v
        }
    }

    companion object {
        /** "sk-ant-…a1b2" for display. */
        fun masked(k: String): String = if (k.length <= 12) "•••" else k.take(7) + "…" + k.takeLast(4)
    }
}
