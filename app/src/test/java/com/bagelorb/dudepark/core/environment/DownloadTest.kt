package com.bagelorb.dudepark.core.environment

import com.bagelorb.dudepark.core.testing.TestKind
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import java.time.Duration
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class DownloadTest {
    /** Downloads from a server on this machine that gives one [answer], or none. */
    private suspend fun download(answer: String?, timeout: Duration = Duration.ofSeconds(10)): String? =
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            server.soTimeout = 5_000 // if it is never asked
            thread(isDaemon = true) {
                if (answer != null) {
                    server.accept().use { socket ->
                        socket.getInputStream().bufferedReader().lineSequence().takeWhile { it.isNotEmpty() }.count()
                        socket.getOutputStream().write(answer.toByteArray())
                    }
                }
            }
            downloadText(URL("http://127.0.0.1:${server.localPort}/style"), timeout)
        }

    @Test
    fun theTextIsWhatTheServerSent() = runTest {
        assertEquals("{\"name\": \"é\"}", download("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n{\"name\": \"é\"}"))
    }

    @Test
    fun anErrorPageIsNoText() = runTest {
        assertNull(download("HTTP/1.1 503 Service Unavailable\r\nConnection: close\r\n\r\nback soon"))
    }

    @Test
    fun aServerThatDoesNotAnswerIsGivenUp() = runTest {
        assertNull(download(answer = null, timeout = Duration.ofMillis(50)))
    }

    @Test
    fun aCancelledDownloadEndsAtOnceAndClosesItsConnection() = runBlocking {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            server.soTimeout = 5_000
            val download = launch(Dispatchers.Default) {
                downloadText(URL("http://127.0.0.1:${server.localPort}/style"), Duration.ofSeconds(20))
            }
            withContext(Dispatchers.IO) {
                server.accept().use { socket ->
                    socket.soTimeout = 5_000
                    val request = socket.getInputStream().bufferedReader()
                    request.lineSequence().takeWhile { it.isNotEmpty() }.count()

                    withTimeout(2_000) { download.cancelAndJoin() }

                    assertNull("closed", request.readLine())
                }
            }
        }
    }

    @Test
    fun withoutAServerThereIsNoText() = runTest {
        val port = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }

        assertNull(downloadText(URL("http://127.0.0.1:$port/style"), Duration.ofSeconds(10)))
    }
}
