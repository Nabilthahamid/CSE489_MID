package com.cse489.landmarks.data.remote

import okhttp3.Interceptor
import okhttp3.Response

/** Appends ?key=... to every request so no call site can forget it. */
class ApiKeyInterceptor(private val apiKey: String) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url.newBuilder().setQueryParameter("key", apiKey).build()
        return chain.proceed(request.newBuilder().url(url).build())
    }
}
