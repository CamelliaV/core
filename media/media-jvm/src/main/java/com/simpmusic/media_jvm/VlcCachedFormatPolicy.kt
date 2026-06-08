package com.simpmusic.media_jvm

import com.maxrave.domain.data.entities.NewFormatEntity
import com.maxrave.domain.extension.now
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

private val cachedMuxedFallbackItags =
    setOf(
        17,
        18,
        22,
        36,
        37,
        38,
        43,
        44,
        45,
        46,
        59,
        78,
        82,
        83,
        84,
        85,
        100,
        101,
        102,
    )

private val cachedRequestedAudioItags = setOf(250, 251, 774)
private val cachedRequestedVideoItags = setOf(134, 136, 137)

internal fun NewFormatEntity.isUsableCachedFormatForPlayback(
    referenceTime: LocalDateTime = now(),
    isVideoContent: Boolean = false,
): Boolean =
    expiredTime > referenceTime &&
        !audioUrl.hasExpiredPlaybackUrl(referenceTime) &&
        !videoUrl.hasExpiredPlaybackUrl(referenceTime) &&
        (!isVideoContent || itag in cachedMuxedFallbackItags || itag in cachedRequestedAudioItags || itag in cachedRequestedVideoItags) &&
        !audioUrl.isManifestPlaybackUrl() &&
        !videoUrl.isManifestPlaybackUrl()

internal fun NewFormatEntity.cachedPlayableSource(shouldRenderVideo: Boolean): PlayableSource? {
    val isMuxedFallback = itag in cachedMuxedFallbackItags
    val muxedVideoUrl =
        if (isMuxedFallback) {
            videoUrl.takeUnless { it.isNullOrEmpty() } ?: audioUrl
        } else {
            null
        }
    val playableVideoUrl = videoUrl.takeUnless { it.isNullOrEmpty() } ?: muxedVideoUrl
    val playableAudioUrl = audioUrl.takeUnless { it.isNullOrEmpty() } ?: muxedVideoUrl

    if (shouldRenderVideo && !playableVideoUrl.isNullOrEmpty()) {
        if (!isMuxedFallback && audioUrl.isNullOrEmpty()) {
            return null
        }
        val audioSlave =
            audioUrl.takeUnless {
                isMuxedFallback || it.isNullOrEmpty() || it == playableVideoUrl
            }
        return PlayableSource(
            isVideo = true,
            url = playableVideoUrl,
            audioSlaveUrl = audioSlave,
        )
    }

    if (!shouldRenderVideo && !playableAudioUrl.isNullOrEmpty()) {
        return PlayableSource(isVideo = false, url = playableAudioUrl)
    }

    return null
}

private fun String?.hasExpiredPlaybackUrl(referenceTime: LocalDateTime): Boolean {
    if (this == null) return false
    val expireSeconds = parseQueryParameter("expire")?.toLongOrNull() ?: return false
    val referenceSeconds = referenceTime.toInstant(TimeZone.currentSystemDefault()).epochSeconds
    return expireSeconds <= referenceSeconds
}

private fun String?.isManifestPlaybackUrl(): Boolean {
    if (this == null) return false
    return contains(".m3u8") || contains(".mpd") || contains("manifest")
}

private fun String.parseQueryParameter(name: String): String? {
    val query = substringAfter('?', missingDelimiterValue = "")
    if (query.isEmpty()) return null
    return query
        .substringBefore('#')
        .split('&')
        .firstNotNullOfOrNull { part ->
            val key = part.substringBefore('=')
            if (key == name) part.substringAfter('=', missingDelimiterValue = "") else null
        }
}
