package com.cse489.landmarks.data.remote

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import retrofit2.Response
import java.io.IOException

internal val ApiJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
    explicitNulls = false
}

/** Executes a Retrofit call and folds every failure mode into [ApiResult]. */
suspend fun <T> safeApiCall(block: suspend () -> Response<T>): ApiResult<T> = try {
    val response = block()
    if (response.isSuccessful) {
        val body = response.body()
        if (body == null) ApiResult.Failure(ApiError.Malformed("empty body")) else ApiResult.Success(body)
    } else {
        ApiResult.Failure(mapHttpError(response.code(), response.errorBody()?.string()))
    }
} catch (e: CancellationException) {
    throw e
} catch (e: IOException) {
    ApiResult.Failure(ApiError.Network(e.message))
} catch (e: SerializationException) {
    ApiResult.Failure(ApiError.Malformed(e.message))
} catch (e: IllegalArgumentException) {
    ApiResult.Failure(ApiError.Malformed(e.message))
}

internal fun mapHttpError(code: Int, rawBody: String?): ApiError {
    val message = runCatching {
        rawBody?.takeIf { it.isNotBlank() }?.let { ApiJson.decodeFromString<ErrorBody>(it).error }
    }.getOrNull()
    return when {
        code == 403 -> ApiError.InvalidKey
        code == 404 -> ApiError.NotFound(message)
        else -> ApiError.Http(code, message)
    }
}
