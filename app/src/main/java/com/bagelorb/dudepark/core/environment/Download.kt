package com.bagelorb.dudepark.core.environment

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The text at [url], or null when it can't be had; [timeout] is for connecting and for each wait for more of it. */
suspend fun downloadText(url: URL, timeout: Duration): String? = withContext(Dispatchers.IO) {
    val connection = url.openConnection() as HttpURLConnection
    connection.connectTimeout = timeout.toMillis().toInt()
    connection.readTimeout = timeout.toMillis().toInt()
    try {
        if (connection.responseCode == HttpURLConnection.HTTP_OK) connection.inputStream.use { it.readBytes().decodeToString() } else null
    } catch (expected: IOException) {
        null // no network, or no answer
    } finally {
        connection.disconnect()
    }
}
