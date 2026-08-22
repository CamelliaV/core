package com.simpmusic.media_jvm

import com.maxrave.domain.data.entities.NewFormatEntity
import com.maxrave.domain.extension.now
import com.maxrave.domain.extension.plusSeconds
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VlcCachedFormatPolicyTest {
    @Test
    fun `expired cached format is not reusable for playback`() {
        val referenceTime = now()
        val format = newFormat(expiredTime = referenceTime.plusSeconds(-1))

        assertFalse(format.isUsableCachedFormatForPlayback(referenceTime))
    }

    @Test
    fun `fresh cached format is reusable for playback`() {
        val referenceTime = now()
        val format = newFormat(expiredTime = referenceTime.plusSeconds(60))

        assertTrue(format.isUsableCachedFormatForPlayback(referenceTime))
    }

    @Test
    fun `video content does not reuse stale low priority audio cache`() {
        val referenceTime = now()
        val format =
            newFormat(
                expiredTime = referenceTime.plusSeconds(60),
                itag = 249,
                audioUrl = "https://example.com/low-priority-audio.webm",
                videoUrl = "https://example.com/video-360p.mp4",
            )

        assertFalse(format.isUsableCachedFormatForPlayback(referenceTime, isVideoContent = true))
    }

    @Test
    fun `song content can still reuse low priority audio cache`() {
        val referenceTime = now()
        val format =
            newFormat(
                expiredTime = referenceTime.plusSeconds(60),
                itag = 249,
                audioUrl = "https://example.com/low-priority-audio.webm",
                videoUrl = "https://example.com/video-360p.mp4",
            )

        assertTrue(format.isUsableCachedFormatForPlayback(referenceTime, isVideoContent = false))
    }

    @Test
    fun `video content can reuse requested audio cache`() {
        val referenceTime = now()
        val format =
            newFormat(
                expiredTime = referenceTime.plusSeconds(60),
                itag = 251,
                audioUrl = "https://example.com/audio.webm",
                videoUrl = "https://example.com/video-360p.mp4",
            )

        assertTrue(format.isUsableCachedFormatForPlayback(referenceTime, isVideoContent = true))
    }

    @Test
    fun `video content can reuse requested video cache`() {
        val referenceTime = now()
        val format =
            newFormat(
                expiredTime = referenceTime.plusSeconds(60),
                itag = 134,
                audioUrl = "https://example.com/audio.webm",
                videoUrl = "https://example.com/video-360p.mp4",
            )

        assertTrue(format.isUsableCachedFormatForPlayback(referenceTime, isVideoContent = true))
    }

    @Test
    fun `video content does not reuse cached hls manifest`() {
        val referenceTime = now()
        val format =
            newFormat(
                expiredTime = referenceTime.plusSeconds(60),
                itag = 91,
                audioUrl = "https://example.com/playlist/index.m3u8",
                videoUrl = "https://example.com/playlist/index.m3u8",
            )

        assertFalse(format.isUsableCachedFormatForPlayback(referenceTime, isVideoContent = true))
    }

    @Test
    fun `cached format is not reusable when playback url expire parameter is stale`() {
        val referenceTime = now()
        val referenceEpochSeconds = referenceTime.toInstant(TimeZone.currentSystemDefault()).epochSeconds
        val format =
            newFormat(
                expiredTime = referenceTime.plusSeconds(60),
                videoUrl = "https://rr.googlevideo.com/videoplayback?expire=${referenceEpochSeconds - 1}&itag=18",
            )

        assertFalse(format.isUsableCachedFormatForPlayback(referenceTime))
    }

    @Test
    fun `fresh cached video urls are handed to VLC without network preflight`() {
        val format =
            newFormat(
                expiredTime = now().plusSeconds(60),
                itag = 251,
                audioUrl = "https://example.com/audio.webm",
                videoUrl = "https://example.com/video-360p.mp4",
            )

        val source = format.cachedPlayableSource(shouldRenderVideo = true)

        assertTrue(source?.isVideo == true)
        assertTrue(source?.url == "https://example.com/video-360p.mp4")
        assertTrue(source?.audioSlaveUrl == "https://example.com/audio.webm")
    }

    @Test
    fun `non muxed cached video without audio is not handed to VLC as video playback`() {
        val format =
            newFormat(
                expiredTime = now().plusSeconds(60),
                itag = 134,
                audioUrl = null,
                videoUrl = "https://example.com/video-360p.mp4",
            )

        val source = format.cachedPlayableSource(shouldRenderVideo = true)

        assertTrue(source == null)
    }

    @Test
    fun `fresh cached audio url is handed to VLC without network preflight`() {
        val format =
            newFormat(
                expiredTime = now().plusSeconds(60),
                audioUrl = "https://example.com/audio.webm",
                videoUrl = "https://example.com/video-360p.mp4",
            )

        val source = format.cachedPlayableSource(shouldRenderVideo = false)

        assertTrue(source?.isVideo == false)
        assertTrue(source?.url == "https://example.com/audio.webm")
    }

    private fun newFormat(
        expiredTime: kotlinx.datetime.LocalDateTime,
        itag: Int = 18,
        audioUrl: String? = null,
        videoUrl: String = "https://example.com/video.mp4",
    ) =
        NewFormatEntity(
            videoId = "video-id",
            itag = itag,
            mimeType = "video/mp4",
            codecs = "avc1, mp4a",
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
