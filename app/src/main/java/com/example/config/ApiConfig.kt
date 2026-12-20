package com.example.config

import android.content.Context
import com.example.R

/**
 * Resolves the hosted API base URL for the native Android app.
 * Native builds must never point at localhost — default is the hosted Render backend.
 */
object ApiConfig {
    const val DEFAULT_RENDER_API_BASE_URL = "https://live-connect-qh01.onrender.com"
    const val HEALTH_PATH = "/api/health"

    fun baseUrl(context: Context): String {
        val fromResources = context.getString(R.string.api_base_url).trim().trimEnd('/')
        if (fromResources.isNotEmpty() && !fromResources.contains("localhost") && !fromResources.contains("127.0.0.1")) {
            return fromResources
        }
        return DEFAULT_RENDER_API_BASE_URL
    }

    fun endpoint(context: Context, path: String): String {
        val cleanPath = if (path.startsWith("/")) path else "/$path"
        return "${baseUrl(context)}$cleanPath"
    }
}
