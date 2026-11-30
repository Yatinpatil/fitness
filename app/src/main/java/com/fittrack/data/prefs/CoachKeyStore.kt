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
 * The Anthropic API key, kept apart from [AppSettings] so JSON backups and CSV exports never include it.
 * It is entered by the user at runtime and never compiled into the app.
 */
class CoachKeyStore(private val context: Context) {
    private val key = stringPreferencesKey("anthropic_api_key")

    val apiKey: Flow<String?> = context.coachKeyStore.data.map { it[key]?.takeIf { k -> k.isNotBlank() } }

    suspend fun get(): String? = apiKey.first()

    suspend fun set(value: String?) {
        context.coachKeyStore.edit { prefs ->
            val v = value?.trim().orEmpty()
            if (v.isEmpty()) prefs.remove(key) else prefs[key] = v
        }
    }

    companion object {
        /** "sk-ant-…a1b2" for display. */
        fun masked(k: String): String = if (k.length <= 12) "•••" else k.take(7) + "…" + k.takeLast(4)
    }
}
