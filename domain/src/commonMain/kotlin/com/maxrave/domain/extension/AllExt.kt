package com.maxrave.domain.extension

import com.maxrave.common.MERGING_DATA_TYPE
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.data.model.cookie.CookieItem
import com.maxrave.domain.data.player.GenericMediaItem
import com.maxrave.domain.data.player.GenericMediaMetadata
import com.maxrave.domain.utils.connectArtists
import com.maxrave.domain.utils.toListName
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

@OptIn(ExperimentalTime::class)
fun now(): LocalDateTime = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())

fun LocalDateTime.isBefore(other: LocalDateTime): Boolean = this < other

fun LocalDateTime.isAfter(other: LocalDateTime): Boolean = this > other

@OptIn(ExperimentalTime::class)
fun LocalDateTime.plusSeconds(seconds: Long): LocalDateTime =
    this
        .toInstant(TimeZone.currentSystemDefault())
        .plus(seconds, DateTimeUnit.SECOND, TimeZone.currentSystemDefault())
        .toLocalDateTime(TimeZone.currentSystemDefault())

fun startTimestampOfThisYear(): LocalDateTime = LocalDateTime(now().year, 1, 1, 0, 0, 0, 0)

fun LocalDateTime.beforeXDays(x: Int): LocalDateTime = this.date.minus(x, DateTimeUnit.DAY).atTime(this.time)

fun GenericMediaItem.isSong(): Boolean = this.metadata.description?.contains(MERGING_DATA_TYPE.SONG) == true

fun GenericMediaItem.isVideo(): Boolean = this.metadata.description?.contains(MERGING_DATA_TYPE.VIDEO) == true

fun GenericMediaItem.isYouTubeFallbackVideo(): Boolean =
    this.metadata.description?.contains(MERGING_DATA_TYPE.YOUTUBE_FALLBACK_VIDEO) == true

fun isYouTubeFallbackVideoType(videoType: String?): Boolean =
    videoType == MERGING_DATA_TYPE.YOUTUBE_FALLBACK_VIDEO

fun isLegacyYouTubeFallbackVideoEntry(
    isAvailable: Boolean,
    videoType: String?,
    thumbnailUrl: String?,
): Boolean =
    videoType.equals(MERGING_DATA_TYPE.VIDEO, ignoreCase = true) &&
        thumbnailUrl?.contains("ytimg.com/vi/") == true

fun normalizedYouTubeFallbackVideoType(
    isAvailable: Boolean,
    videoType: String?,
    thumbnailUrl: String?,
): String =
    if (
        isYouTubeFallbackVideoType(videoType) ||
        isLegacyYouTubeFallbackVideoEntry(isAvailable, videoType, thumbnailUrl)
    ) {
        MERGING_DATA_TYPE.YOUTUBE_FALLBACK_VIDEO
    } else {
        videoType ?: ""
    }

fun normalizedYouTubeFallbackAvailability(
    isAvailable: Boolean,
    videoType: String?,
    thumbnailUrl: String?,
): Boolean =
    if (
        isYouTubeFallbackVideoType(videoType) ||
        isLegacyYouTubeFallbackVideoEntry(isAvailable, videoType, thumbnailUrl)
    ) {
        true
    } else {
        isAvailable
    }

fun SongEntity.normalizedYouTubeFallbackSongEntity(): SongEntity {
    val normalizedVideoType =
        normalizedYouTubeFallbackVideoType(
            isAvailable = isAvailable,
            videoType = videoType,
            thumbnailUrl = thumbnails,
        )
    val normalizedIsAvailable =
        normalizedYouTubeFallbackAvailability(
            isAvailable = isAvailable,
            videoType = videoType,
            thumbnailUrl = thumbnails,
        )
    return if (normalizedVideoType == videoType && normalizedIsAvailable == isAvailable) {
        this
    } else {
        copy(
            isAvailable = normalizedIsAvailable,
            videoType = normalizedVideoType,
        )
    }
}

fun GenericMediaItem.shouldShowPlaybackVideo(
    watchVideoInsteadOfPlayingAudio: Boolean,
    playYouTubeFallbackVideo: Boolean,
): Boolean =
    when {
        isYouTubeFallbackVideo() -> playYouTubeFallbackVideo
        isVideo() -> watchVideoInsteadOfPlayingAudio
        else -> false
    }

fun playbackMediaDescription(
    isSong: Boolean,
    videoType: String?,
): String =
    when {
        videoType == MERGING_DATA_TYPE.YOUTUBE_FALLBACK_VIDEO ->
            "${MERGING_DATA_TYPE.SONG}|${MERGING_DATA_TYPE.YOUTUBE_FALLBACK_VIDEO}"
        isSong -> MERGING_DATA_TYPE.SONG
        else -> MERGING_DATA_TYPE.VIDEO
    }

fun GenericMediaItem.toSongEntity(): SongEntity =
    SongEntity(
        videoId = this.mediaId,
        albumId = null,
        albumName = this.metadata.albumTitle.toString(),
        artistId = null,
        artistName = listOf(this.metadata.artist.toString()),
        duration = "",
        durationSeconds = 0,
        isAvailable = true,
        isExplicit = false,
        likeStatus = "INDIFFERENT",
        thumbnails = this.metadata.artworkUri.toString(),
        title = this.metadata.title.toString(),
        videoType = if (this.isYouTubeFallbackVideo()) MERGING_DATA_TYPE.YOUTUBE_FALLBACK_VIDEO else "",
        category = "",
        resultType = "",
        liked = false,
        totalPlayTime = 0,
        downloadState = 0,
    )

fun SongEntity.toGenericMediaItem(): GenericMediaItem {
    val isSong = (this.thumbnails?.contains("w544") == true && this.thumbnails.contains("h544"))
    val normalizedVideoType =
        normalizedYouTubeFallbackVideoType(
            isAvailable = this.isAvailable,
            videoType = this.videoType,
            thumbnailUrl = this.thumbnails,
        )
    return GenericMediaItem(
        mediaId = this.videoId,
        uri = this.videoId,
        metadata =
            GenericMediaMetadata(
                title = this.title,
                artist = this.artistName?.connectArtists(),
                albumTitle = this.albumName,
                artworkUri = this.thumbnails,
                description =
                    playbackMediaDescription(isSong, normalizedVideoType),
            ),
        customCacheKey = this.videoId,
    )
}

fun Track.toGenericMediaItem(): GenericMediaItem {
    var thumbUrl =
        this.thumbnails?.last()?.url
            ?: "http://i.ytimg.com/vi/${this.videoId}/maxresdefault.jpg"
    if (thumbUrl.contains("w120")) {
        thumbUrl = Regex("([wh])120").replace(thumbUrl, "$1544")
    }
    val artistName: String = this.artists.toListName().connectArtists()
    val isSong =
        (
            this.thumbnails?.last()?.height != 0 &&
                this.thumbnails?.last()?.height == this.thumbnails?.last()?.width &&
                this.thumbnails?.last()?.height != null
        ) &&
            (!thumbUrl.contains("hq720") && !thumbUrl.contains("maxresdefault"))
    return GenericMediaItem(
        mediaId = this.videoId,
        uri = this.videoId,
        metadata =
            GenericMediaMetadata(
                title = this.title,
                artist = artistName,
                albumTitle = this.album?.name,
                artworkUri = thumbUrl,
                description =
                    playbackMediaDescription(isSong, this.videoType),
            ),
        customCacheKey = this.videoId,
    )
}

fun CookieItem.Content.toNetscapeFormat(includeSubdomains: Boolean = true): String {
    with(this) {
        val stringList =
            listOf(
                domain,
                includeSubdomains.toString().uppercase(),
                path,
                isSecure.toString().uppercase(),
                expiresUtc.toString(),
                name,
                value,
            )

        val builder = StringBuilder(stringList.first())

        for (s in stringList.subList(1, stringList.size)) {
            if (s.isNotEmpty()) {
                if (builder.isNotEmpty()) {
                    builder.append("\u0009")
                }
                builder.append(s)
            }
        }
        return builder.toString()
    }
}

fun CookieItem.toNetScapeString(): String =
    "# Netscape HTTP Cookie File\n" +
        "# WebView Generated by the SimpMusic app\n" +
        "# This is a generated file! Do not edit.\n\n" +
        this.content
            .fold(StringBuilder("")) { acc, cookie ->
                acc.append(cookie.toNetscapeFormat()).append("\n")
            }.toString()

/**
 * Decodes HTML entities in a string to their corresponding characters.
 * Handles both named entities (e.g. &amp;) and numeric entities (e.g. &#39; &#x27;).
 */
fun decodeHtmlEntities(text: String): String {
    // Named HTML entities
    val namedEntities =
        mapOf(
            "&apos;" to "'",
            "&quot;" to "\"",
            "&amp;" to "&",
            "&lt;" to "<",
            "&gt;" to ">",
            "&#x27;" to "'",
            "&#x22;" to "\"",
            "&#x26;" to "&",
            "&#x3C;" to "<",
            "&#x3E;" to ">",
        )

    var result = text

    // Replace named entities
    for ((entity, char) in namedEntities) {
        result = result.replace(entity, char, ignoreCase = true)
    }

    // Replace hex numeric entities: &#xHH; or &#xHH (with or without semicolon)
    result =
        Regex("""&#x([0-9a-fA-F]+);?""").replace(result) { match ->
            val codePoint = match.groupValues[1].toIntOrNull(16)
            if (codePoint != null) {
                Char(codePoint).toString()
            } else {
                match.value
            }
        }

    // Replace decimal numeric entities: &#DD; or &#DD (with or without semicolon)
    result =
        Regex("""&#(\d+);?""").replace(result) { match ->
            val codePoint = match.groupValues[1].toIntOrNull()
            if (codePoint != null) {
                Char(codePoint).toString()
            } else {
                match.value
            }
        }

    return result
}
