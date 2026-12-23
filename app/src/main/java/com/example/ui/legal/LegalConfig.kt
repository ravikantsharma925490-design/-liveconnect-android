package com.example.ui.legal

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.config.ApiConfig

object LegalConfig {
    const val APP_NAME = "LiveConnect"
    const val SUPPORT_EMAIL = "support@liveconnect.app"
    const val LAST_UPDATED = "December 2026"
    const val EFFECTIVE_DATE = "December 1, 2026"
    const val ADMOB_PRIVACY_URL = "https://policies.google.com/privacy"

    fun webBaseUrl(context: Context): String = ApiConfig.baseUrl(context).trimEnd('/')

    fun termsUrl(context: Context): String = "${webBaseUrl(context)}/terms"

    fun privacyUrl(context: Context): String = "${webBaseUrl(context)}/privacy"

    fun openExternalUrl(context: Context, url: String): Boolean = runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)

    fun openSupportEmail(context: Context, subject: String = "LiveConnect Support Inquiry"): Boolean {
        val encodedSubject = Uri.encode(subject)
        val mailto = "mailto:$SUPPORT_EMAIL?subject=$encodedSubject"
        val openedMailApp = runCatching {
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse(mailto)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (openedMailApp) return true
        return openInGmailWeb(context, subject)
    }

    fun openInGmailWeb(context: Context, subject: String = "LiveConnect Support Inquiry"): Boolean {
        val url = "https://mail.google.com/mail/?view=cm&fs=1&to=${Uri.encode(SUPPORT_EMAIL)}&su=${Uri.encode(subject)}"
        return openExternalUrl(context, url)
    }
}
