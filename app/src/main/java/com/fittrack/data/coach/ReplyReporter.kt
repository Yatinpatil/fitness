package com.fittrack.data.coach

import com.fittrack.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Sends a report about a coach reply to the developer without leaving the app (Google Play's AI-generated content
 * policy). Reports go to a Google Form when one is configured in release.properties; otherwise the screen falls back
 * to an email draft. Only the reply, the reason, the person's note and model/version details are sent.
 */
object ReplyReporter {
    private val http by lazy { OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).build() }

    private val fields: List<String> get() = BuildConfig.REPORT_FORM_FIELDS.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    /** True when reports can be posted in-app. */
    val inApp: Boolean get() = BuildConfig.REPORT_FORM_URL.startsWith("https://") && fields.size >= 4

    val email: String get() = BuildConfig.SUPPORT_EMAIL

    suspend fun send(reason: String, reply: String, details: String, note: String): Boolean = withContext(Dispatchers.IO) {
        if (!inApp) return@withContext false
        val f = fields
        val body = FormBody.Builder()
            .add(f[0], reason)
            .add(f[1], reply.take(4000))
            .add(f[2], details)
            .add(f[3], note.take(1000))
            .build()
        runCatching {
            http.newCall(Request.Builder().url(BuildConfig.REPORT_FORM_URL).post(body).build()).execute().use { it.code in 200..399 }
        }.getOrDefault(false)
    }
}
