package com.maxrave.data.repository

import com.maxrave.kotlinytmusicscraper.models.response.PlayerResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StreamRepositoryImplTest {
    @Test
    fun playbackUrlKeepsExtractorIdentityParametersButRemovesRange() {
        val sourceUrl = "https://example.com/videoplayback?itag=18&cpn=fromExtractor&pppid=videoId&range=0-1234&sig=ok#fragment"

        val playbackUrl =
            appendPlaybackQueryParameters(
                sourceUrl = sourceUrl,
                cpn = "fromRepository",
                contentLength = 1234,
                isManifestUrl = false,
            )

        assertEquals("https://example.com/videoplayback?itag=18&cpn=fromExtractor&pppid=videoId&sig=ok#fragment", playbackUrl)
    }

    @Test
    fun playbackUrlDoesNotAppendTrackingOrQueryRangeParameters() {
        val playbackUrl =
            appendPlaybackQueryParameters(
                sourceUrl = "https://example.com/videoplayback?itag=140",
                cpn = "fromRepository",
                contentLength = 1234,
                isManifestUrl = false,
            )

        assertEquals(
            "https://example.com/videoplayback?itag=140",
            playbackUrl,
        )
    }

    @Test
    fun manifestPlaybackUrlKeepsExistingParameters() {
        val sourceUrl = "https://example.com/manifest.mpd?cpn=fromExtractor&range=0-1234"

        val playbackUrl =
            appendPlaybackQueryParameters(
                sourceUrl = sourceUrl,
                cpn = "fromRepository",
                contentLength = 1234,
                isManifestUrl = true,
            )

        assertEquals(sourceUrl, playbackUrl)
    }

    @Test
    fun muxedFallbackFormatIsCachedAsAudioCapableSourceByDefault() {
        val muxedFormat = format(itag = 18, url = "https://example.com/muxed.mp4", width = 640)

        val cachedUrls =
            cachedPlaybackUrls(
                selectedFormat = muxedFormat,
                videoFormat = muxedFormat,
                muxed = false,
            )

        assertEquals("https://example.com/muxed.mp4", cachedUrls.audioUrl)
        assertEquals("https://example.com/muxed.mp4", cachedUrls.videoUrl)
    }

    @Test
    fun audioOnlyFormatIsCachedAsAudioSource() {
        val audioFormat = format(itag = 251, url = "https://example.com/audio.webm", width = null)
        val videoFormat = format(itag = 136, url = "https://example.com/video.mp4", width = 1280)

        val cachedUrls =
            cachedPlaybackUrls(
                selectedFormat = audioFormat,
                videoFormat = videoFormat,
                muxed = false,
            )

        assertEquals("https://example.com/audio.webm", cachedUrls.audioUrl)
        assertEquals("https://example.com/video.mp4", cachedUrls.videoUrl)
    }

    @Test
    fun fallbackVideoModeCachesVideoOnlyWithSelectedAudioSlave() {
        val audioFormat = format(itag = 251, url = "https://example.com/audio.webm?itag=251&cpn=old&pppid=id&range=0-123", width = null)
        val videoFormat = format(itag = 136, url = "https://example.com/video.mp4?itag=136&cpn=old&pppid=id&range=0-456", width = 1280)

        val cachedUrls =
            cachedPlaybackUrls(
                selectedFormat = videoFormat,
                videoFormat = videoFormat,
                audioFormat = audioFormat,
                muxed = true,
                playFallbackVideo = true,
                cpn = "new",
                isManifestUrl = { false },
            )

        assertEquals("https://example.com/audio.webm?itag=251&cpn=old&pppid=id", cachedUrls.audioUrl)
        assertEquals("https://example.com/video.mp4?itag=136&cpn=old&pppid=id", cachedUrls.videoUrl)
    }

    @Test
    fun fallbackAudioModeCachesMuxedFallbackAsAudioCapableSource() {
        val muxedFormat = format(itag = 18, url = "https://example.com/muxed.mp4", width = 640)

        val cachedUrls =
            cachedPlaybackUrls(
                selectedFormat = muxedFormat,
                videoFormat = muxedFormat,
                audioFormat = muxedFormat,
                muxed = true,
                playFallbackVideo = false,
            )

        assertEquals("https://example.com/muxed.mp4", cachedUrls.audioUrl)
        assertEquals("https://example.com/muxed.mp4", cachedUrls.videoUrl)
    }

    @Test
    fun videoFallbackAudioModePrefersMuxedFallbackBeforeLowerPriorityAudio() {
        val lowPriorityAudio = format(itag = 249, url = "https://example.com/low-audio.webm", width = null)
        val muxedFormat = format(itag = 18, url = "https://example.com/muxed.mp4", width = 640)

        val selectedFormat =
            selectPlaybackFormat(
                formatList = listOf(lowPriorityAudio, muxedFormat),
                isVideo = false,
                muxed = false,
                playFallbackVideo = false,
                preferMuxedFallbackBeforeOtherAudio = true,
                audioItag = 251,
                videoItag = 134,
                isManifestUrl = { false },
            )

        assertEquals(muxedFormat, selectedFormat)
    }

    @Test
    fun fallbackVideoModePrefersRequestedQualityBeforeHighResolutionManifest() {
        val requestedVideo = format(itag = 134, url = "https://example.com/360p.mp4", width = 640)
        val highResolutionManifest = format(itag = 308, url = "https://example.com/manifest.mpd", width = 2560)
        val muxedFormat = format(itag = 18, url = "https://example.com/muxed.mp4", width = 640)

        val selectedFormat =
            selectPlaybackFormat(
                formatList = listOf(highResolutionManifest, requestedVideo, muxedFormat),
                isVideo = false,
                muxed = true,
                playFallbackVideo = true,
                audioItag = 251,
                videoItag = 134,
                isManifestUrl = { it.endsWith(".mpd") },
            )

        assertEquals(requestedVideo, selectedFormat)
    }

    @Test
    fun fallbackVideoModePrefersDirectMuxedBeforeManifestFallback() {
        val highResolutionManifest = format(itag = 96, url = "https://example.com/manifest.mpd", width = 1920)
        val muxedFormat = format(itag = 18, url = "https://example.com/muxed.mp4", width = 640)

        val selectedFormat =
            selectPlaybackFormat(
                formatList = listOf(highResolutionManifest, muxedFormat),
                isVideo = false,
                muxed = true,
                playFallbackVideo = true,
                audioItag = 251,
                videoItag = 134,
                isManifestUrl = { it.endsWith(".mpd") },
            )

        assertEquals(muxedFormat, selectedFormat)
    }

    private fun format(
        itag: Int,
        url: String,
        width: Int?,
    ): PlayerResponse.StreamingData.Format =
        PlayerResponse.StreamingData.Format(
            itag = itag,
            url = url,
            mimeType = "",
            bitrate = 0,
            width = width,
            height = width?.let { 720 },
            contentLength = null,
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
