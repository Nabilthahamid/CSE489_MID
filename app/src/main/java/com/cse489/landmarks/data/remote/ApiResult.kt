package com.cse489.landmarks.data.remote

/** Every network outcome is mapped into this type; callers never see raw exceptions. */
sealed interface ApiResult<out T> {
    data class Success<T>(val value: T) : ApiResult<T>
    data class Failure(val error: ApiError) : ApiResult<Nothing>
}

sealed interface ApiError {
    /** No connectivity, DNS failure, timeout... */
    data class Network(val detail: String? = null) : ApiError

    /** HTTP 403 {"error":"invalid_or_expired_key"} */
    data object InvalidKey : ApiError

    /** HTTP 404 (unknown landmark / job_not_found) */
    data class NotFound(val detail: String? = null) : ApiError

    /** Any other 4xx/5xx */
    data class Http(val code: Int, val detail: String? = null) : ApiError

    /** 2xx but body could not be decoded. */
    data class Malformed(val detail: String? = null) : ApiError
}

/** True when trying again later could plausibly succeed (as opposed to a permanent rejection). */
val ApiError.isTransient: Boolean
    get() = when (this) {
        is ApiError.Network -> true
        is ApiError.Http -> code >= 500 || code == 408 || code == 429
        is ApiError.Malformed -> true
        ApiError.InvalidKey, is ApiError.NotFound -> false
    }

fun ApiError.userMessage(): String = when (this) {
    is ApiError.Network -> "Can't reach the server. Check your internet connection."
    ApiError.InvalidKey -> "Invalid or expired API key"
    is ApiError.NotFound -> detail?.let { "Not found: $it" } ?: "The requested item no longer exists."
    is ApiError.Http -> "Server error ($code)" + (detail?.let { ": $it" } ?: "")
    is ApiError.Malformed -> "The server sent an unexpected response."
}

inline fun <T, R> ApiResult<T>.map(transform: (T) -> R): ApiResult<R> = when (this) {
    is ApiResult.Success -> ApiResult.Success(transform(value))
    is ApiResult.Failure -> this
}
