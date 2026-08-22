package com.simpmusic.media_jvm

import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

class VlcGoogleVideoRangeProxyTest {
    private val servers = mutableListOf<HttpServer>()

    @After
    fun tearDown() {
        servers.forEach { it.stop(0) }
        servers.clear()
    }

    @Test
    fun `proxy streams full response when vlc omits range`() {
        val upstreamRange = AtomicReference<String?>()
        val upstream = startUpstream(upstreamRange)

        val proxyUrl =
            VlcGoogleVideoRangeProxy.rewrite(
                PlayableSource(isVideo = false, url = upstream),
                forceProxy = true,
            ).url

        val connection = URL(proxyUrl).openConnection() as HttpURLConnection

        assertEquals(200, connection.responseCode)
        assertEquals("ok", connection.inputStream.readBytes().decodeToString())
        assertEquals(null, upstreamRange.get())
    }

    @Test
    fun `proxy forwards vlc range when present`() {
        val upstreamRange = AtomicReference<String?>()
        val upstream = startUpstream(upstreamRange)

        val proxyUrl =
            VlcGoogleVideoRangeProxy.rewrite(
                PlayableSource(isVideo = false, url = upstream),
                forceProxy = true,
            ).url

        val connection = URL(proxyUrl).openConnection() as HttpURLConnection
        connection.setRequestProperty("Range", "bytes=12-34")

        assertEquals(206, connection.responseCode)
        assertEquals("bytes=12-34", upstreamRange.get())
    }

    @Test
    fun `proxy forwards youtube cookie to upstream media request`() {
        val upstreamRange = AtomicReference<String?>()
        val upstreamCookie = AtomicReference<String?>()
        val upstream = startUpstream(upstreamRange, cookieRef = upstreamCookie)

        val proxyUrl =
            VlcGoogleVideoRangeProxy.rewrite(
                PlayableSource(isVideo = false, url = upstream),
                forceProxy = true,
                cookieHeader = "LOGIN_INFO=login; SAPISID=sapisid",
            ).url

        val connection = URL(proxyUrl).openConnection() as HttpURLConnection

        assertEquals(200, connection.responseCode)
        assertEquals("LOGIN_INFO=login; SAPISID=sapisid", upstreamCookie.get())
    }

    @Test
    fun `proxy omits upstream cookie when no youtube cookie is available`() {
        val upstreamRange = AtomicReference<String?>()
        val upstreamCookie = AtomicReference<String?>()
        val upstream = startUpstream(upstreamRange, cookieRef = upstreamCookie)

        val proxyUrl =
            VlcGoogleVideoRangeProxy.rewrite(
                PlayableSource(isVideo = false, url = upstream),
                forceProxy = true,
            ).url

        val connection = URL(proxyUrl).openConnection() as HttpURLConnection

        assertEquals(200, connection.responseCode)
        assertEquals(null, upstreamCookie.get())
    }

    @Test
    fun `proxy forwards upstream media request through configured http proxy`() {
        val proxiedRequestUri = AtomicReference<String?>()
        val httpProxy = startHttpProxy(proxiedRequestUri)

        val proxyUrl =
            VlcGoogleVideoRangeProxy.rewrite(
                PlayableSource(isVideo = false, url = "http://upstream.example/audio"),
                forceProxy = true,
                upstreamProxy = Proxy(Proxy.Type.HTTP, httpProxy.address),
            ).url

        val connection = URL(proxyUrl).openConnection() as HttpURLConnection

        assertEquals(200, connection.responseCode)
        assertEquals("proxied", connection.inputStream.readBytes().decodeToString())
        assertEquals("http://upstream.example/audio", proxiedRequestUri.get())
    }

    @Test
    fun `proxy forwards vlc open ended range without truncating`() {
        val upstreamRange = AtomicReference<String?>()
        val upstream = startUpstream(upstreamRange)

        val proxyUrl =
            VlcGoogleVideoRangeProxy.rewrite(
                PlayableSource(isVideo = false, url = upstream),
                forceProxy = true,
            ).url

        val connection = URL(proxyUrl).openConnection() as HttpURLConnection
        connection.setRequestProperty("Range", "bytes=1048576-")

        assertEquals(206, connection.responseCode)
        assertEquals("bytes=1048576-", upstreamRange.get())
    }

    @Test
    fun `proxy handles vlc head without forwarding head upstream`() {
        val upstreamRange = AtomicReference<String?>()
        val upstreamMethod = AtomicReference<String?>()
        val upstream = startUpstream(upstreamRange, upstreamMethod)

        val proxyUrl =
            VlcGoogleVideoRangeProxy.rewrite(
                PlayableSource(isVideo = false, url = upstream),
                forceProxy = true,
            ).url

        val connection = URL(proxyUrl).openConnection() as HttpURLConnection
        connection.requestMethod = "HEAD"

        assertEquals(200, connection.responseCode)
        assertEquals("GET", upstreamMethod.get())
        assertEquals(null, upstreamRange.get())
    }

    @Test
    fun `proxy leaves non googlevideo urls alone`() {
        val source = PlayableSource(isVideo = false, url = "https://example.com/audio.webm")

        val rewritten = VlcGoogleVideoRangeProxy.rewrite(source)

        assertEquals(source, rewritten)
        assertFalse(rewritten.url.startsWith("http://127.0.0.1:"))
    }

    @Test
    fun `proxy leaves googlevideo url direct when no cookie or upstream proxy`() {
        val source =
            PlayableSource(
                isVideo = false,
                url = "https://r1---sn-abc.googlevideo.com/videoplayback?id=abc123",
            )

        val rewritten = VlcGoogleVideoRangeProxy.rewrite(source)

        assertEquals(source, rewritten)
        assertFalse(rewritten.url.startsWith("http://127.0.0.1:"))
    }

    @Test
    fun `proxy routes googlevideo url through local proxy when youtube cookie present`() {
        val source =
            PlayableSource(
                isVideo = false,
                url = "https://r1---sn-abc.googlevideo.com/videoplayback?id=abc123",
            )

        val rewritten =
            VlcGoogleVideoRangeProxy.rewrite(
                source,
                cookieHeader = "LOGIN_INFO=login; SAPISID=sapisid",
            )

        assertTrue(rewritten.url.startsWith("http://127.0.0.1:"))
    }

    @Test
    fun `proxy routes googlevideo url through local proxy when upstream proxy present`() {
        val source =
            PlayableSource(
                isVideo = false,
                url = "https://r1---sn-abc.googlevideo.com/videoplayback?id=abc123",
            )

        val rewritten =
            VlcGoogleVideoRangeProxy.rewrite(
                source,
                upstreamProxy = Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", 1)),
            )

        assertTrue(rewritten.url.startsWith("http://127.0.0.1:"))
    }

    @Test
    fun `preflight detects forbidden upstream media before vlc playback`() {
        val upstreamRange = AtomicReference<String?>()
        val upstreamCookie = AtomicReference<String?>()
        val upstream = startUpstream(upstreamRange, cookieRef = upstreamCookie, status = 403)

        val result =
            VlcGoogleVideoRangeProxy.preflight(
                upstream,
                cookieHeader = "LOGIN_INFO=login; SAPISID=sapisid",
            )

        assertEquals(VlcGoogleVideoRangeProxy.PreflightResult.FORBIDDEN, result)
        assertEquals("bytes=0-0", upstreamRange.get())
        assertEquals("LOGIN_INFO=login; SAPISID=sapisid", upstreamCookie.get())
    }

    private fun startUpstream(
        rangeRef: AtomicReference<String?>,
        methodRef: AtomicReference<String?> = AtomicReference(),
        cookieRef: AtomicReference<String?> = AtomicReference(),
        status: Int = 200,
    ): String {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "test-upstream").apply { isDaemon = true }
        }
        server.createContext("/audio") { exchange ->
            methodRef.set(exchange.requestMethod)
            rangeRef.set(exchange.requestHeaders.getFirst("Range"))
            cookieRef.set(exchange.requestHeaders.getFirst("Cookie"))
            if (exchange.requestMethod == "HEAD") {
                exchange.sendResponseHeaders(405, -1)
                exchange.close()
                return@createContext
            }
            val response = "ok".toByteArray()
            val range = exchange.requestHeaders.getFirst("Range")
            exchange.responseHeaders.add("Content-Type", "audio/webm")
            exchange.responseHeaders.add("Accept-Ranges", "bytes")
            if (range != null) {
                exchange.responseHeaders.add("Content-Range", "bytes 0-1/${response.size}")
            }
            val responseStatus =
                if (status >= 400) {
                    status
                } else if (range == null) {
                    status
                } else {
                    206
                }
            exchange.sendResponseHeaders(responseStatus, response.size.toLong())
            exchange.responseBody.use { it.write(response) }
        }
        server.start()
        servers.add(server)
        return "http://127.0.0.1:${server.address.port}/audio"
    }

    private fun startHttpProxy(requestUriRef: AtomicReference<String?>): HttpServer {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "test-http-proxy").apply { isDaemon = true }
        }
        server.createContext("/") { exchange ->
            requestUriRef.set(exchange.requestURI.toString())
            val response = "proxied".toByteArray()
            exchange.responseHeaders.add("Content-Type", "text/plain")
            exchange.sendResponseHeaders(200, response.size.toLong())
            exchange.responseBody.use { it.write(response) }
        }
        server.start()
        servers.add(server)
        return server
    }
}
