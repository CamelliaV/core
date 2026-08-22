package com.simpmusic.media_jvm

import com.maxrave.logger.Logger
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

internal object VlcGoogleVideoRangeProxy {
    private const val TAG = "VlcGoogleVideoRangeProxy"

    enum class PreflightResult {
        PLAYABLE,
        FORBIDDEN,
        UNKNOWN,
    }

    private data class UpstreamMedia(
        val url: String,
        val cookieHeader: String?,
        val proxy: Proxy?,
    )

    private val upstreamUrls = ConcurrentHashMap<String, UpstreamMedia>()

    @Volatile
    private var server: HttpServer? = null

    fun rewrite(
        source: PlayableSource,
        forceProxy: Boolean = false,
        cookieHeader: String? = null,
        upstreamProxy: Proxy? = null,
    ): PlayableSource =
        source.copy(
            url = proxyUrlIfNeeded(source.url, forceProxy, cookieHeader, upstreamProxy),
            audioSlaveUrl = source.audioSlaveUrl?.let { proxyUrlIfNeeded(it, forceProxy, cookieHeader, upstreamProxy) },
        )

    fun preflight(
        url: String,
        cookieHeader: String? = null,
        upstreamProxy: Proxy? = null,
        connectTimeoutMs: Int = 4_000,
        readTimeoutMs: Int = 4_000,
    ): PreflightResult {
        var connection: HttpURLConnection? = null
        return try {
            connection =
                if (upstreamProxy != null) {
                    URL(url).openConnection(upstreamProxy) as HttpURLConnection
                } else {
                    URL(url).openConnection() as HttpURLConnection
                }
            connection.instanceFollowRedirects = true
            connection.requestMethod = "GET"
            connection.connectTimeout = connectTimeoutMs
            connection.readTimeout = readTimeoutMs
            connection.setRequestProperty("Range", "bytes=0-0")
            connection.setRequestProperty("User-Agent", YOUTUBE_WEB_USER_AGENT)
            connection.setRequestProperty("Referer", YOUTUBE_MUSIC_REFERRER)
            connection.setRequestProperty("Accept", "*/*")
            cookieHeader?.takeIf { it.isNotBlank() }?.let {
                connection.setRequestProperty("Cookie", it)
            }

            val status = connection.responseCode
            Logger.d(TAG, "Preflight media url host=${URL(url).host} cookie=${!cookieHeader.isNullOrBlank()} proxy=${upstreamProxy != null} status=$status")
            when (status) {
                HttpURLConnection.HTTP_UNAUTHORIZED,
                HttpURLConnection.HTTP_FORBIDDEN,
                -> PreflightResult.FORBIDDEN

                in 200..399 -> PreflightResult.PLAYABLE
                else -> PreflightResult.UNKNOWN
            }
        } catch (e: Exception) {
            Logger.w(TAG, "Preflight media url failed: ${e.message}")
            PreflightResult.UNKNOWN
        } finally {
            connection?.disconnect()
        }
    }

    private fun proxyUrlIfNeeded(
        url: String,
        forceProxy: Boolean,
        cookieHeader: String?,
        upstreamProxy: Proxy?,
    ): String {
        if (!forceProxy && !url.isGoogleVideoUrl()) return url

        // HLS/DASH manifests must reach VLC's demuxer directly. The byte-range
        // proxy below treats its target as a single media file, so a manifest
        // would be streamed as raw bytes and VLC would hit instant EOF
        // (PLAYING -> ENDED at position 0). VLC fetches the manifest and its
        // chunks itself, applying the per-request UA/referer from buildVlcOptions.
        if (url.isManifestUrl()) return url

        // Only route through the local proxy when it actually adds something:
        // injecting a YouTube Cookie (libVLC's HTTP access can't carry it) or
        // forwarding through an upstream HTTP/SOCKS proxy. For anonymous playback
        // VLC fetches googlevideo directly with the UA/referer set in
        // buildVlcOptions, so proxying would only add a localhost hop plus a
        // fresh TCP+TLS handshake per range request — pure latency. forceProxy
        // keeps the test/escape hatch working.
        val needsProxy = forceProxy || !cookieHeader.isNullOrBlank() || upstreamProxy != null
        if (!needsProxy) return url

        val id = stableId(url)
        upstreamUrls[id] =
            UpstreamMedia(
                url = url,
                cookieHeader = cookieHeader?.takeIf { it.isNotBlank() },
                proxy = upstreamProxy,
            )
        val localServer = ensureServer()
        val localUrl = "http://127.0.0.1:${localServer.address.port}/stream/$id"
        Logger.d(TAG, "Proxying media URL id=${id.take(12)} host=${runCatching { URL(url).host }.getOrDefault("unknown")}")
        return localUrl
    }

    private fun ensureServer(): HttpServer {
        server?.let { return it }

        synchronized(this) {
            server?.let { return it }
            val created = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            created.executor =
                Executors.newCachedThreadPool { runnable ->
                    Thread(runnable, "simpmusic-vlc-range-proxy").apply { isDaemon = true }
                }
            created.createContext("/stream") { exchange -> handle(exchange) }
            created.start()
            server = created
            return created
        }
    }

    private fun handle(exchange: HttpExchange) {
        try {
            val id = exchange.requestURI.path.substringAfterLast('/', missingDelimiterValue = "")
            val upstreamMedia = upstreamUrls[id]
            if (upstreamMedia == null) {
                exchange.sendResponseHeaders(404, -1)
                return
            }

            val isHead = exchange.requestMethod.equals("HEAD", ignoreCase = true)
            val incomingRange = exchange.requestHeaders.getFirst("Range")?.takeIf { it.isNotBlank() }
            val upstreamMethod = if (isHead) "GET" else exchange.requestMethod
            val connection =
                if (upstreamMedia.proxy != null) {
                    URL(upstreamMedia.url).openConnection(upstreamMedia.proxy) as HttpURLConnection
                } else {
                    URL(upstreamMedia.url).openConnection() as HttpURLConnection
                }
            connection.instanceFollowRedirects = true
            connection.requestMethod = upstreamMethod
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            incomingRange?.let { connection.setRequestProperty("Range", it) }
            connection.setRequestProperty("User-Agent", YOUTUBE_WEB_USER_AGENT)
            connection.setRequestProperty("Referer", YOUTUBE_MUSIC_REFERRER)
            connection.setRequestProperty("Accept", "*/*")
            upstreamMedia.cookieHeader?.let { connection.setRequestProperty("Cookie", it) }

            val status = connection.responseCode
            Logger.d(
                TAG,
                "Proxy request id=${id.take(12)} method=${exchange.requestMethod} upstreamMethod=$upstreamMethod range=${incomingRange ?: "none"} cookie=${upstreamMedia.cookieHeader != null} proxy=${upstreamMedia.proxy != null} status=$status",
            )
            if (status >= 400) {
                Logger.w(TAG, "Proxy upstream error id=${id.take(12)} status=$status")
            }
            copyHeader(connection, exchange, "Content-Type")
            copyHeader(connection, exchange, "Content-Length")
            copyHeader(connection, exchange, "Content-Range")
            copyHeader(connection, exchange, "Accept-Ranges")

            val length = connection.getHeaderFieldLong("Content-Length", -1)
            exchange.sendResponseHeaders(status, if (isHead) -1 else length)

            if (!isHead) {
                val input =
                    if (status >= 400) {
                        connection.errorStream
                    } else {
                        connection.inputStream
                    }
                input?.use { stream ->
                    exchange.responseBody.use { output ->
                        stream.copyTo(output)
                    }
                }
            }
            connection.disconnect()
        } catch (e: Exception) {
            Logger.w(TAG, "Proxy request failed: ${e.message}")
            runCatching { exchange.sendResponseHeaders(502, -1) }
        } finally {
            exchange.close()
        }
    }

    private fun copyHeader(
        connection: HttpURLConnection,
        exchange: HttpExchange,
        name: String,
    ) {
        connection.getHeaderField(name)?.let { value ->
            exchange.responseHeaders.add(name, value)
        }
    }

    private fun stableId(url: String): String =
        MessageDigest
            .getInstance("SHA-256")
            .digest(url.toByteArray())
            .joinToString("") { byte -> "%02x".format(byte) }
}
