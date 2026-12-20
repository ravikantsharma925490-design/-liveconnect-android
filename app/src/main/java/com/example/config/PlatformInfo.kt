package com.example.config

import android.content.Context
import android.os.Build
import com.example.BuildConfig

data class PlatformDetails(
    val isNativeAndroid: Boolean = true,
    val platformName: String = "android",
    val applicationId: String = BuildConfig.APPLICATION_ID,
    val versionName: String = BuildConfig.VERSION_NAME,
    val versionCode: Int = BuildConfig.VERSION_CODE,
    val androidSdkInt: Int = Build.VERSION.SDK_INT,
    val deviceLabel: String = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
)

object PlatformInfo {
    const val IS_NATIVE: Boolean = true

    fun details(context: Context): PlatformDetails = PlatformDetails(
        isNativeAndroid = true,
        platformName = "android",
        applicationId = context.packageName,
        versionName = BuildConfig.VERSION_NAME,
        versionCode = BuildConfig.VERSION_CODE,
        androidSdkInt = Build.VERSION.SDK_INT,
        deviceLabel = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
    )
}
