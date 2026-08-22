package com.maxrave.media3.di

import com.maxrave.domain.data.entities.NewFormatEntity
import com.maxrave.domain.extension.now
import com.maxrave.domain.extension.plusSeconds
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Media3CachedFormatPolicyTest {
    @Test
    fun freshCachedFormatIsReusableForPlayback() {
        val format = newFormat(expiredTime = now().plusSeconds(60))

        assertTrue(format.hasFreshPlaybackUrls())
    }

    @Test
    fun videoContentDoesNotReuseStaleLowPriorityAudioCache() {
        val format =
            newFormat(
                expiredTime = now().plusSeconds(60),
                itag = 249,
                audioUrl = "https://example.com/low-priority-audio.webm",
                videoUrl = "https://example.com/video.mp4",
            )

        assertFalse(format.hasFreshPlaybackUrls(isVideoContent = true))
    }

    @Test
    fun videoContentCanReuseRequestedAudioCache() {
        val format =
            newFormat(
                expiredTime = now().plusSeconds(60),
                itag = 251,
                audioUrl = "https://example.com/audio.webm",
                videoUrl = "https://example.com/video.mp4",
            )

        assertTrue(format.hasFreshPlaybackUrls(isVideoContent = true))
    }

    @Test
    fun videoContentCanReuseRequestedVideoCache() {
        val format =
            newFormat(
                expiredTime = now().plusSeconds(60),
                itag = 134,
                audioUrl = "https://example.com/audio.webm",
                videoUrl = "https://example.com/video-360p.mp4",
            )

        assertTrue(format.hasFreshPlaybackUrls(isVideoContent = true))
    }

    @Test
    fun videoContentDoesNotReuseCachedHlsManifest() {
        val format =
            newFormat(
                expiredTime = now().plusSeconds(60),
                itag = 91,
                audioUrl = "https://example.com/playlist/index.m3u8",
                videoUrl = "https://example.com/playlist/index.m3u8",
            )

        assertFalse(format.hasFreshPlaybackUrls(isVideoContent = true))
    }

    @Test
    fun cachedFormatIsNotReusableWhenPlaybackUrlExpireParameterIsStale() {
        val referenceTime = now()
        val referenceEpochSeconds = referenceTime.toInstant(TimeZone.currentSystemDefault()).epochSeconds
        val format =
            newFormat(
                expiredTime = referenceTime.plusSeconds(60),
                audioUrl = "https://rr.googlevideo.com/videoplayback?expire=${referenceEpochSeconds - 1}&itag=251",
            )

        assertFalse(format.hasFreshPlaybackUrls())
    }

    private fun newFormat(
        expiredTime: kotlinx.datetime.LocalDateTime,
        itag: Int = 251,
        audioUrl: String? = "https://example.com/audio.webm",
        videoUrl: String? = "https://example.com/video.mp4",
    ) = NewFormatEntity(
        videoId = "video-id",
        itag = itag,
        mimeType = "audio/webm",
        codecs = "opus",
        bitrate = 0,
        sampleRate = null,
        contentLength = null,
        loudnessDb = null,
        lengthSeconds = 60,
        playbackTrackingVideostatsPlaybackUrl = null,
        playbackTrackingAtrUrl = null,
        playbackTrackingVideostatsWatchtimeUrl = null,
        expiredTime = expiredTime,
        cpn = "cpn",
        audioUrl = audioUrl,
        videoUrl = videoUrl,
    )
}
