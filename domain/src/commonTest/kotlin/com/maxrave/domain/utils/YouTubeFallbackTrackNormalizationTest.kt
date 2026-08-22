package com.maxrave.domain.utils

import com.maxrave.common.MERGING_DATA_TYPE
import com.maxrave.domain.extension.shouldShowPlaybackVideo
import com.maxrave.domain.extension.toGenericMediaItem
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.data.model.searchResult.songs.Thumbnail
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class YouTubeFallbackTrackNormalizationTest {
    @Test
    fun `legacy local youtube video entries are read back as playable fallback music`() {
        val track =
            songEntity(
                isAvailable = false,
                videoType = "video",
            ).toTrack()

        assertTrue(track.isAvailable)
        assertEquals(MERGING_DATA_TYPE.YOUTUBE_FALLBACK_VIDEO, track.videoType)
    }

    @Test
    fun `legacy playable youtube video entries are read back as fallback music`() {
        val track =
            songEntity(
                isAvailable = true,
                videoType = MERGING_DATA_TYPE.VIDEO,
            ).toTrack()

        assertTrue(track.isAvailable)
        assertEquals(MERGING_DATA_TYPE.YOUTUBE_FALLBACK_VIDEO, track.videoType)
    }

    @Test
    fun `restored legacy youtube video entries show fallback playback video`() {
        val mediaItem =
            songEntity(
                isAvailable = true,
                videoType = MERGING_DATA_TYPE.VIDEO,
            ).toTrack()
                .toGenericMediaItem()

        assertTrue(
            mediaItem.shouldShowPlaybackVideo(
                watchVideoInsteadOfPlayingAudio = false,
                playYouTubeFallbackVideo = true,
            ),
        )
    }

    @Test
    fun `playlist youtube fallback tracks are stored as available`() {
        val song =
            track(
                isAvailable = false,
                videoType = MERGING_DATA_TYPE.YOUTUBE_FALLBACK_VIDEO,
            ).toSongEntity()

        assertTrue(song.isAvailable)
        assertEquals(MERGING_DATA_TYPE.YOUTUBE_FALLBACK_VIDEO, song.videoType)
    }

    private fun songEntity(
        isAvailable: Boolean,
        videoType: String,
    ) = SongEntity(
        videoId = "lYB12YhG6RQ",
        artistName = listOf("Finding Purposes"),
        duration = "3:16",
        durationSeconds = 196,
        isAvailable = isAvailable,
        isExplicit = false,
        likeStatus = "INDIFFERENT",
        thumbnails = "https://i.ytimg.com/vi/lYB12YhG6RQ/maxresdefault.jpg",
        title = "Misty Sea Story Ending Choir Theme",
        videoType = videoType,
        category = null,
        resultType = null,
    )

    private fun track(
        isAvailable: Boolean,
        videoType: String,
    ) = Track(
        album = null,
        artists = emptyList(),
        duration = "3:16",
        durationSeconds = 196,
        isAvailable = isAvailable,
        isExplicit = false,
        likeStatus = "INDIFFERENT",
        thumbnails = listOf(Thumbnail(720, "https://i.ytimg.com/vi/lYB12YhG6RQ/maxresdefault.jpg", 1280)),
        title = "Misty Sea Story Ending Choir Theme",
        videoId = "lYB12YhG6RQ",
        videoType = videoType,
        category = null,
        feedbackTokens = null,
        resultType = null,
    )
}
