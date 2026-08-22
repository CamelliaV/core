package com.simpmusic.media_jvm

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VlcFallbackPolicyTest {
    @Test
    fun `audio playback failure can prefer muxed audio fallback`() {
        val policy = VlcFallbackPolicy(maxRetryCount = 2)

        assertFalse(policy.shouldUseMuxedAudioFallback("video-id"))

        policy.markAudioFallbackToMuxed("video-id")

        assertTrue(policy.shouldUseMuxedAudioFallback("video-id"))
    }
}
