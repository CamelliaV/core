package com.simpmusic.media_jvm

import java.util.concurrent.ConcurrentHashMap

internal class VlcFallbackPolicy(
    private val maxRetryCount: Int,
) {
    private val audioOnlyVideoIds = ConcurrentHashMap.newKeySet<String>()
    private val muxedAudioFallbackVideoIds = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var retryVideoId: String? = null

    @Volatile
    private var retryCount = 0

    fun shouldForceAudioOnly(
        videoId: String,
        requestedForceAudioOnly: Boolean,
    ): Boolean = requestedForceAudioOnly || audioOnlyVideoIds.contains(videoId)

    fun markVideoFallbackToAudio(videoId: String) {
        audioOnlyVideoIds.add(videoId)
        retryVideoId = videoId
        retryCount = 0
    }

    fun shouldUseMuxedAudioFallback(videoId: String): Boolean = muxedAudioFallbackVideoIds.contains(videoId)

    fun markAudioFallbackToMuxed(videoId: String) {
        muxedAudioFallbackVideoIds.add(videoId)
        retryVideoId = videoId
        retryCount = 0
    }

    fun consumeRetry(videoId: String): Boolean {
        if (retryVideoId != videoId) {
            retryVideoId = videoId
            retryCount = 0
        }
        if (retryCount >= maxRetryCount) return false

        retryCount++
        return true
    }

    fun currentRetryCount(videoId: String): Int = if (retryVideoId == videoId) retryCount else 0
}
