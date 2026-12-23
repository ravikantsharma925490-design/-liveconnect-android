package com.example.config

import android.content.Context
import com.example.BuildConfig
import com.example.R

/**
 * Resolves the hosted API base URL for the native Android app.
 * Native builds must never point at localhost — default is the hosted Render backend.
 */
object ApiConfig {
    const val DEFAULT_RENDER_API_BASE_URL = "https://live-connect-qh01.onrender.com"
    const val HEALTH_PATH = "/api/health"

    private fun isUsableRemoteUrl(url: String): Boolean =
        url.isNotEmpty() && !url.contains("localhost") && !url.contains("127.0.0.1")

    fun baseUrl(context: Context): String {
        val fromBuildConfig = BuildConfig.VITE_API_BASE_URL.trim().trimEnd('/')
        if (isUsableRemoteUrl(fromBuildConfig)) {
            return fromBuildConfig
        }
        val fromResources = context.getString(R.string.api_base_url).trim().trimEnd('/')
        if (isUsableRemoteUrl(fromResources)) {
            return fromResources
        }
        return DEFAULT_RENDER_API_BASE_URL
    }

    fun endpoint(context: Context, path: String): String {
        val cleanPath = if (path.startsWith("/")) path else "/$path"
        return "${baseUrl(context)}$cleanPath"
    }
}
