package com.simpmusic.media_jvm

import org.junit.Assert.assertEquals
import org.junit.Test

class VlcPlaybackStarterTest {
    @Test
    fun `audio source disables VLC video output even when url is muxed video`() {
        val options =
            buildVlcOptions(
                PlayableSource(
                    isVideo = false,
                    url = "https://example.com/muxed-video.mp4",
                ),
            )

        assertEquals(listOf(":no-video", ":http-reconnect"), options.toList())
    }

    @Test
    fun `googlevideo audio source sends youtube http identity headers`() {
        val options =
            buildVlcOptions(
                PlayableSource(
                    isVideo = false,
                    url = "https://rr4---sn.example.googlevideo.com/videoplayback?itag=251",
                ),
            )

        assertEquals(
            listOf(
                ":http-user-agent=Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36",
                ":http-referrer=https://music.youtube.com/",
                ":no-video",
                ":http-reconnect",
            ),
            options.toList(),
        )
    }

    @Test
    fun `video source keeps VLC video output for embedded player`() {
        val options =
            buildVlcOptions(
                PlayableSource(
                    isVideo = true,
                    url = "https://example.com/video.mp4",
                    audioSlaveUrl = "https://example.com/audio.webm",
                ),
            )

        assertEquals(
            listOf(
                ":input-slave=https://example.com/audio.webm",
                ":network-caching=3000",
                ":http-reconnect",
            ),
            options.toList(),
        )
    }

    @Test
    fun `factory uses low startup network cache`() {
        assertEquals(
            "--network-caching=1000",
            buildVlcFactoryArgs().first { it.startsWith("--network-caching=") },
        )
    }

    @Test
    fun `precache only prepares the next track by default`() {
        assertEquals(1, DEFAULT_MAX_PRECACHE_COUNT)
    }

    @Test
    fun `paused startup prepares media without blocking start-paused latch`() {
        val controls = RecordingControls()

        VlcPlaybackStarter(controls).start(
            url = "https://example.com/video.mp4",
            options = arrayOf(":network-caching=15000"),
            shouldPlay = false,
        )

        assertEquals(
            listOf(
                "attach",
                "prepare:https://example.com/video.mp4::network-caching=15000",
            ),
            controls.calls,
        )
    }

    @Test
    fun `play startup prepares media and lets adapter trigger play once`() {
        val controls = RecordingControls()

        VlcPlaybackStarter(controls).start(
            url = "https://example.com/audio.webm",
            options = emptyArray(),
            shouldPlay = true,
        )

        assertEquals(
            listOf(
                "attach",
                "prepare:https://example.com/audio.webm:",
            ),
            controls.calls,
        )
    }

    @Test
    fun `embedded preview video attaches surface before playback`() {
        val controls = RecordingControls()

        startEmbeddedVlcVideo(
            controls = controls,
            url = "https://example.com/canvas.mp4",
        )

        assertEquals(
            listOf(
                "attach",
                "play:https://example.com/canvas.mp4::network-caching=3000, :http-reconnect",
            ),
            controls.calls,
        )
    }

    private class RecordingControls : VlcMediaControls {
        val calls = mutableListOf<String>()

        override fun attachVideoSurface() {
            calls.add("attach")
        }

        override fun play(url: String, options: Array<String>) {
            calls.add("play:$url:${options.joinToString()}")
        }

        override fun prepare(url: String, options: Array<String>) {
            calls.add("prepare:$url:${options.joinToString()}")
        }
    }
}
