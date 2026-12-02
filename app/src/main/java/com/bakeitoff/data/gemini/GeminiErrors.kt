package com.bakeitoff.data.gemini

import java.io.IOException
import java.io.InterruptedIOException

/** Gemini answered with an HTTP error. [status] is the API's own status, e.g. "UNAVAILABLE". */
class GeminiApiException(val httpCode: Int, val status: String?, detail: String) :
    IOException("Gemini API error $httpCode${status?.let { " $it" } ?: ""}: $detail")

/** Gemini answered 200 but with no text (blocked, cut off, etc.). Retrying won't help. */
class GeminiEmptyResponseException(message: String) : IOException(message)

enum class GeminiFailure {
    /** The uploaded video isn't ACTIVE yet: wait and ask again. */
    FILE_NOT_READY,
    /** 429: this key is out of quota, rotate to the next one. */
    QUOTA,
    /** 5xx: Google is overloaded or hiccuping, back off and retry. */
    SERVER_BUSY,
    /** 403: the uploaded file belongs to another key, upload it again with the current one. */
    FILE_ACCESS_DENIED,
    /** Timeout, no connection, connection reset: retry a few times. */
    NETWORK,
    /** Anything else (bad request, invalid key, blocked answer): retrying won't fix it. */
    FATAL
}

/**
 * Decides what to do with a failed Gemini call from the HTTP code and the API status, instead
 * of searching the error message for words like "429" or "processing" — the message carries
 * the API's own text, so any error that happened to mention one of them was misclassified.
 */
object GeminiErrorClassifier {

    fun classify(e: Throwable): GeminiFailure = when (e) {
        is GeminiApiException -> when {
            e.httpCode == 429 -> GeminiFailure.QUOTA
            e.httpCode in SERVER_ERRORS -> GeminiFailure.SERVER_BUSY
            e.status == "FAILED_PRECONDITION" -> GeminiFailure.FILE_NOT_READY
            e.httpCode == 403 -> GeminiFailure.FILE_ACCESS_DENIED
            else -> GeminiFailure.FATAL
        }
        is GeminiEmptyResponseException -> GeminiFailure.FATAL
        is IOException -> GeminiFailure.NETWORK
        else -> if (hasTimeoutCause(e)) GeminiFailure.NETWORK else GeminiFailure.FATAL
    }

    /** Wait before retry number [attempt] (1-based) after a 5xx. */
    fun serverBackoffMillis(attempt: Int): Long =
        SERVER_BACKOFF_SECONDS[(attempt - 1).coerceIn(0, SERVER_BACKOFF_SECONDS.lastIndex)] * 1000L

    private fun hasTimeoutCause(e: Throwable): Boolean {
        var current: Throwable? = e
        while (current != null) {
            if (current is InterruptedIOException) return true
            current = current.cause
        }
        return false
    }

    private val SERVER_ERRORS = setOf(500, 502, 503, 504)
    private val SERVER_BACKOFF_SECONDS = longArrayOf(5, 10, 20, 30)
}
