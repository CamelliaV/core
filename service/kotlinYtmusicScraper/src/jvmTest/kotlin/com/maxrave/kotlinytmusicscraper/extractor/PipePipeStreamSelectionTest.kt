package com.maxrave.kotlinytmusicscraper.extractor

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PipePipeStreamSelectionTest {
    @Test
    fun acceptsMuxedOnlyStreamsAsPlayable() {
        val streams = listOf(18 to "https://example.com/muxed.mp4")

        assertTrue(streams.hasRequiredItags())
        assertTrue(streams.hasMuxedFallbackItags())
        assertFalse(streams.hasRequiredAudioVideoItags())
    }

    @Test
    fun rejectsManifestOnlyStreamsAsPlayableMuxedFallback() {
        val streams = listOf(96 to "https://example.com/manifest.mpd")

        assertFalse(streams.hasRequiredItags())
        assertFalse(streams.hasMuxedFallbackItags())
    }

    @Test
    fun rejectsVideoOnlyStreamsWithoutAudio() {
        val streams = listOf(136 to "https://example.com/video.mp4")

        assertFalse(streams.hasRequiredItags())
        assertFalse(streams.hasMuxedFallbackItags())
    }

    @Test
    fun keepsPipePipeStreamsWhenHeadCheckFailsAndBravePipeHasNoReplacement() {
        val streams =
            listOf(
                251 to "https://example.com/audio.webm",
                136 to "https://example.com/video.mp4",
            )

        assertEquals(streams, streams.withBravePipeFallback(emptyList()))
    }

    @Test
    fun prefersBravePipeReplacementAfterPipePipeHeadCheckFails() {
        val pipePipeStreams =
            listOf(
                251 to "https://example.com/pipe-audio.webm",
                136 to "https://example.com/pipe-video.mp4",
            )
        val bravePipeStreams =
            listOf(
                251 to "https://example.com/brave-audio.webm",
                136 to "https://example.com/brave-video.mp4",
            )

        assertEquals(bravePipeStreams, pipePipeStreams.withBravePipeFallback(bravePipeStreams))
    }

    @Test
    fun fallsBackToBravePipeWhenPipePipeRequiredStreamsAreUnreachable() {
        val pipePipeStreams =
            listOf(
                251 to "https://example.com/dead-audio.webm",
                136 to "https://example.com/dead-video.mp4",
            )
        val bravePipeStreams =
            listOf(
                251 to "https://example.com/live-audio.webm",
                136 to "https://example.com/live-video.mp4",
            )

        val selectedStreams =
            pipePipeStreams.selectReachablePipePipeStreams(
                bravePipeStreams = bravePipeStreams,
                isReachable = { url -> "live" in url },
            )

        assertEquals(bravePipeStreams, selectedStreams)
    }

    @Test
    fun removesUnreachableRequiredStreamsEvenWhenMuxedFallbackIsReachable() {
        val pipePipeStreams =
            listOf(
                18 to "https://example.com/live-muxed.mp4",
                251 to "https://example.com/dead-audio.webm",
                140 to "https://example.com/dead-m4a.m4a",
                134 to "https://example.com/dead-video.mp4",
                315 to "https://example.com/unprobed-high-video.webm",
            )

        val selectedStreams =
            pipePipeStreams.selectReachablePipePipeStreams(
                bravePipeStreams = emptyList(),
                isReachable = { url -> "live" in url },
            )

        assertEquals(
            listOf(
                18 to "https://example.com/live-muxed.mp4",
                315 to "https://example.com/unprobed-high-video.webm",
            ),
            selectedStreams,
        )
    }

    @Test
    fun headCheckForwardsCookieWhenProvided() {
        val receivedCookie = AtomicReference<String?>()
        val receivedMethod = AtomicReference<String?>()
        val receivedRange = AtomicReference<String?>()
        val server =
            HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
                executor =
                    Executors.newSingleThreadExecutor { runnable ->
                        Thread(runnable, "stream-health-check-test").apply { isDaemon = true }
                    }
                createContext("/audio") { exchange ->
                    receivedMethod.set(exchange.requestMethod)
                    receivedRange.set(exchange.requestHeaders.getFirst("Range"))
                    receivedCookie.set(exchange.requestHeaders.getFirst("Cookie"))
                    exchange.sendResponseHeaders(204, -1)
                    exchange.close()
                }
                start()
            }

        try {
            val url = "http://127.0.0.1:${server.address.port}/audio"

            assertTrue(headCheckStreamUrl(url, cookie = "LOGIN_INFO=login; SAPISID=sapisid"))
            assertEquals("GET", receivedMethod.get())
            assertEquals("bytes=0-", receivedRange.get())
            assertEquals("LOGIN_INFO=login; SAPISID=sapisid", receivedCookie.get())
        } finally {
            server.stop(0)
        }
    }
}
