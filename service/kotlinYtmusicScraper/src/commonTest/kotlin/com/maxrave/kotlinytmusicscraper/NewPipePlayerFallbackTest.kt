package com.maxrave.kotlinytmusicscraper

import com.maxrave.kotlinytmusicscraper.models.ResponseContext
import com.maxrave.kotlinytmusicscraper.models.Thumbnail
import com.maxrave.kotlinytmusicscraper.models.Thumbnails
import com.maxrave.kotlinytmusicscraper.models.response.PlayerResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NewPipePlayerFallbackTest {
    @Test
    fun buildsStreamingDataFromExtractorStreamsWhenYouTubeMusicRejectsTheVideo() {
        val response =
            playerResponse(
                status = "ERROR",
                streamingData = null,
            )

        val fallback =
            response.withPlayableNewPipeStreams(
                listOf(
                    251 to "https://example.com/audio.webm",
                    18 to "https://example.com/muxed.mp4",
                ),
            )

        assertNotNull(fallback)
        val audioFormat = fallback.streamingData?.adaptiveFormats?.single { it.itag == 251 }
        val muxedFormat = fallback.streamingData?.formats?.single { it.itag == 18 }

        assertNotNull(audioFormat)
        assertEquals("https://example.com/audio.webm", audioFormat.url)
        assertTrue(audioFormat.isAudio)

        assertNotNull(muxedFormat)
        assertEquals("https://example.com/muxed.mp4", muxedFormat.url)
        assertFalse(muxedFormat.isAudio)
    }

    @Test
    fun buildsStreamingDataFromMuxedOnlyExtractorStream() {
        val response =
            playerResponse(
                status = "ERROR",
                streamingData = null,
            )

        val fallback =
            response.withPlayableNewPipeStreams(
                listOf(18 to "https://example.com/muxed.mp4"),
            )

        assertNotNull(fallback)
        val muxedFormat = fallback.streamingData?.formats?.single { it.itag == 18 }

        assertNotNull(muxedFormat)
        assertEquals("https://example.com/muxed.mp4", muxedFormat.url)
        assertFalse(muxedFormat.isAudio)
        assertNull(muxedFormat.contentLength)
    }

    @Test
    fun fillsExistingFormatsWhenYouTubeMusicReturnedFormatMetadataWithoutUrls() {
        val response =
            playerResponse(
                status = "OK",
                streamingData =
                    PlayerResponse.StreamingData(
                        hlsManifestUrl = null,
                        formats = listOf(format(itag = 18, url = null, width = 640, height = 360)),
                        adaptiveFormats = listOf(format(itag = 251, url = null, width = null, height = null)),
                        expiresInSeconds = 123,
                    ),
            )

        val fallback =
            response.withPlayableNewPipeStreams(
                listOf(
                    251 to "https://example.com/audio.webm",
                    18 to "https://example.com/muxed.mp4",
                ),
            )

        assertNotNull(fallback)
        assertEquals(123, fallback.streamingData?.expiresInSeconds)
        assertEquals("https://example.com/audio.webm", fallback.streamingData?.adaptiveFormats?.single { it.itag == 251 }?.url)
        assertEquals("https://example.com/muxed.mp4", fallback.streamingData?.formats?.single { it.itag == 18 }?.url)
    }

    @Test
    fun dropsExistingPlayableUrlsWhenExtractorOnlyReturnsMuxedFallbackStreams() {
        val staleAudioUrl = "https://example.com/stale-audio.webm"
        val staleVideoUrl = "https://example.com/stale-video.mp4"
        val hlsUrl = "https://example.com/fallback.m3u8"
        val response =
            playerResponse(
                status = "OK",
                streamingData =
                    PlayerResponse.StreamingData(
                        hlsManifestUrl = null,
                        formats = listOf(format(itag = 18, url = "https://example.com/stale-muxed.mp4", width = 640, height = 360)),
                        adaptiveFormats =
                            listOf(
                                format(itag = 251, url = staleAudioUrl, width = null, height = null),
                                format(itag = 134, url = staleVideoUrl, width = 640, height = 360),
                            ),
                        expiresInSeconds = 123,
                    ),
            )

        val fallback = response.withPlayableNewPipeStreams(listOf(91 to hlsUrl))

        assertNotNull(fallback)
        val formats = fallback.streamingData?.formats.orEmpty() + fallback.streamingData?.adaptiveFormats.orEmpty()
        assertEquals(hlsUrl, fallback.streamingData?.formats?.single { it.itag == 91 }?.url)
        assertFalse(formats.any { it.url == staleAudioUrl })
        assertFalse(formats.any { it.url == staleVideoUrl })
        assertFalse(formats.any { it.itag == 18 })
        assertFalse(formats.any { it.itag == 251 })
        assertFalse(formats.any { it.itag == 134 })
    }

    @Test
    fun returnsNullWhenExtractorHasNoStreams() {
        val response = playerResponse(status = "ERROR", streamingData = null)

        assertNull(response.withPlayableNewPipeStreams(emptyList()))
    }

    @Test
    fun detectsPlayableNativeStreamingUrls() {
        val response =
            playerResponse(
                status = "OK",
                streamingData =
                    PlayerResponse.StreamingData(
                        hlsManifestUrl = null,
                        formats = emptyList(),
                        adaptiveFormats = listOf(format(itag = 251, url = "https://example.com/audio.webm", width = null, height = null)),
                        expiresInSeconds = 123,
                    ),
            )

        assertTrue(response.hasPlayableStreamingUrls())
    }

    @Test
    fun rejectsNativeStreamingDataWithoutUrls() {
        val response =
            playerResponse(
                status = "OK",
                streamingData =
                    PlayerResponse.StreamingData(
                        hlsManifestUrl = null,
                        formats = listOf(format(itag = 18, url = null, width = 640, height = 360)),
                        adaptiveFormats = listOf(format(itag = 251, url = "", width = null, height = null)),
                        expiresInSeconds = 123,
                    ),
            )

        assertFalse(response.hasPlayableStreamingUrls())
    }

    @Test
    fun probeUrlsPreferCheapPlayableCandidatesBeforeHighResolutionVideo() {
        val response =
            playerResponse(
                status = "OK",
                streamingData =
                    PlayerResponse.StreamingData(
                        hlsManifestUrl = "https://example.com/manifest.mpd",
                        formats =
                            listOf(
                                format(itag = 18, url = "https://example.com/muxed-360p.mp4", width = 640, height = 360),
                                format(itag = 96, url = "https://example.com/manifest.mpd", width = 1920, height = 1080),
                            ),
                        adaptiveFormats =
                            listOf(
                                format(itag = 315, url = "https://example.com/2160p.webm", width = 3840, height = 2160),
                                format(itag = 134, url = "https://example.com/360p.mp4", width = 640, height = 360),
                                format(itag = 251, url = "https://example.com/audio.webm", width = null, height = null),
                            ),
                        expiresInSeconds = 123,
                    ),
            )

        val probeUrls = response.newPipeProbeUrls()

        assertEquals("https://example.com/audio.webm", probeUrls.first())
        assertTrue(probeUrls.indexOf("https://example.com/360p.mp4") < probeUrls.indexOf("https://example.com/2160p.webm"))
        assertEquals("https://example.com/manifest.mpd", probeUrls.last())
    }

    private fun playerResponse(
        status: String,
        streamingData: PlayerResponse.StreamingData?,
    ): PlayerResponse =
        PlayerResponse(
            responseContext = ResponseContext(serviceTrackingParams = null),
            playabilityStatus = PlayerResponse.PlayabilityStatus(status = status, reason = "Music client rejected this video"),
            playerConfig = null,
            streamingData = streamingData,
            videoDetails =
                PlayerResponse.VideoDetails(
                    videoId = "video-id",
                    title = "Title",
                    author = "Author",
                    channelId = "channel-id",
                    authorAvatar = null,
                    authorSubCount = null,
                    lengthSeconds = "180",
                    musicVideoType = null,
                    viewCount = null,
                    thumbnail = Thumbnails(listOf(Thumbnail("https://example.com/thumb.jpg", 120, 90))),
                    description = null,
                ),
            playbackTracking = null,
            captions = null,
        )

    private fun format(
        itag: Int,
        url: String?,
        width: Int?,
        height: Int?,
    ): PlayerResponse.StreamingData.Format =
        PlayerResponse.StreamingData.Format(
            itag = itag,
            url = url,
            mimeType = "",
            bitrate = 0,
            width = width,
            height = height,
            contentLength = 0,
            quality = "",
            fps = null,
            qualityLabel = null,
            averageBitrate = 0,
            audioQuality = null,
            approxDurationMs = null,
            audioSampleRate = null,
            audioChannels = null,
            loudnessDb = null,
            lastModified = 0,
            signatureCipher = null,
        )
}
