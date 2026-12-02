package com.bakeitoff.data.gemini

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class GeminiErrorClassifierTest {

    private fun classify(e: Throwable) = GeminiErrorClassifier.classify(e)

    @Test
    fun `429 is a quota error`() {
        assertEquals(GeminiFailure.QUOTA, classify(GeminiApiException(429, "RESOURCE_EXHAUSTED", "Quota exceeded")))
    }

    @Test
    fun `5xx means the server is busy`() {
        listOf(500, 502, 503, 504).forEach {
            assertEquals(GeminiFailure.SERVER_BUSY, classify(GeminiApiException(it, "UNAVAILABLE", "overloaded")))
        }
    }

    @Test
    fun `failed precondition means the video is still processing`() {
        assertEquals(
            GeminiFailure.FILE_NOT_READY,
            classify(GeminiApiException(400, "FAILED_PRECONDITION", "The File is not in an ACTIVE state"))
        )
    }

    @Test
    fun `403 asks for a new upload`() {
        assertEquals(GeminiFailure.FILE_ACCESS_DENIED, classify(GeminiApiException(403, "PERMISSION_DENIED", "no access")))
    }

    @Test
    fun `words in the message no longer decide the outcome`() {
        // Used to be retried as "video processing" / "quota" just because of the words.
        assertEquals(GeminiFailure.FATAL, classify(GeminiApiException(400, "INVALID_ARGUMENT", "error processing request 429")))
    }

    @Test
    fun `an answer without text is fatal`() {
        assertEquals(GeminiFailure.FATAL, classify(GeminiEmptyResponseException("finishReason=SAFETY")))
    }

    @Test
    fun `timeouts and connection failures are retried as network errors`() {
        assertEquals(GeminiFailure.NETWORK, classify(SocketTimeoutException("timeout")))
        assertEquals(GeminiFailure.NETWORK, classify(UnknownHostException("generativelanguage.googleapis.com")))
        assertEquals(GeminiFailure.NETWORK, classify(IOException("connection reset")))
    }

    @Test
    fun `other exceptions are fatal`() {
        assertEquals(GeminiFailure.FATAL, classify(IllegalStateException("bad json")))
    }

    @Test
    fun `server backoff grows and then stays at 30s`() {
        assertEquals(listOf(5_000L, 10_000L, 20_000L, 30_000L, 30_000L, 30_000L), (1..6).map(GeminiErrorClassifier::serverBackoffMillis))
    }
}
