package com.example.config

import okhttp3.Interceptor
import okhttp3.Response

/**
 * Adds the Bearer session token header to every outgoing backend API request.
 */
class AuthHeaderInterceptor(
    private val tokenProvider: () -> String?
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val token = tokenProvider()?.trim()
        val builder = original.newBuilder()
            .header("Accept", "application/json")
            .header("X-Client-Platform", "android")

        if (!token.isNullOrEmpty() && original.header("Authorization") == null) {
            builder.header("Authorization", "Bearer $token")
        }

        return chain.proceed(builder.build())
    }
}
