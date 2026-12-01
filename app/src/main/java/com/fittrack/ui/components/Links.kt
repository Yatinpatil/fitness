package com.fittrack.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.fittrack.BuildConfig

/** Opens the published privacy policy in the browser. */
fun openPrivacyPolicy(context: Context) = openUrl(context, BuildConfig.PRIVACY_POLICY_URL)

fun openUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, url, Toast.LENGTH_LONG).show()
    }
}

/** Opens an email draft to the support address. */
fun emailSupport(context: Context, subject: String = "FitNiti feedback") {
    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
        .putExtra(Intent.EXTRA_EMAIL, arrayOf(BuildConfig.SUPPORT_EMAIL))
        .putExtra(Intent.EXTRA_SUBJECT, "$subject (${BuildConfig.VERSION_NAME})")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, BuildConfig.SUPPORT_EMAIL, Toast.LENGTH_LONG).show()
    }
}
