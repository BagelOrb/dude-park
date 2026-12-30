package com.bagelorb.dudepark.core.environment

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * The text at [url], or null when it can't be had; [timeout] is for connecting and for each wait for more of it. A cancellation doesn't
 * wait for the server: the connection is closed behind it.
 */
suspend fun downloadText(url: URL, timeout: Duration): String? = suspendCancellableCoroutine { waiting ->
    val connection = url.openConnection() as HttpURLConnection
    connection.connectTimeout = timeout.toMillis().toInt()
    connection.readTimeout = timeout.toMillis().toInt()
    val io = Dispatchers.IO.asExecutor()
    // What a connection throws because it was closed goes to a caller that is gone, so nowhere.
    io.execute { waiting.resumeWith(runCatching { connection.readText() }) }
    waiting.invokeOnCancellation { io.execute(connection::disconnect) } // closing is network too, which the main thread may not do
}

private fun HttpURLConnection.readText(): String? = try {
    if (responseCode == HttpURLConnection.HTTP_OK) inputStream.use { it.readBytes().decodeToString() } else null
} catch (expected: IOException) {
    null // no network, or no answer
} finally {
    disconnect()
}
