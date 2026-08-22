package com.maxrave.domain.extension

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlaybackUrlExtTest {
    @Test
    fun playbackUrlIsExpiredWhenExpireParameterIsStale() {
        val referenceTime = now()
        val referenceEpochSeconds = referenceTime.toInstant(TimeZone.currentSystemDefault()).epochSeconds
        val url = "https://rr.googlevideo.com/videoplayback?expire=${referenceEpochSeconds - 1}&itag=251"

        assertTrue(url.hasExpiredPlaybackUrl(referenceTime))
    }

    @Test
    fun playbackUrlIsFreshWhenExpireParameterIsInTheFuture() {
        val referenceTime = now()
        val referenceEpochSeconds = referenceTime.toInstant(TimeZone.currentSystemDefault()).epochSeconds
        val url = "https://rr.googlevideo.com/videoplayback?expire=${referenceEpochSeconds + 60}&itag=251"

        assertFalse(url.hasExpiredPlaybackUrl(referenceTime))
    }

    @Test
    fun playbackUrlWithoutExpireParameterIsNotTreatedAsExpired() {
        assertFalse("https://example.com/audio.webm?itag=251".hasExpiredPlaybackUrl(now()))
    }
}
