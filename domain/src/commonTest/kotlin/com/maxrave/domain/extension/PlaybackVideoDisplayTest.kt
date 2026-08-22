package com.maxrave.domain.extension

import com.maxrave.common.MERGING_DATA_TYPE
import com.maxrave.domain.data.player.GenericMediaItem
import com.maxrave.domain.data.player.GenericMediaMetadata
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlaybackVideoDisplayTest {
    @Test
    fun `regular video follows regular video playback setting only`() {
        val item = mediaItem(MERGING_DATA_TYPE.VIDEO)

        assertFalse(
            item.shouldShowPlaybackVideo(
                watchVideoInsteadOfPlayingAudio = false,
                playYouTubeFallbackVideo = false,
            ),
        )
        assertFalse(
            item.shouldShowPlaybackVideo(
                watchVideoInsteadOfPlayingAudio = false,
                playYouTubeFallbackVideo = true,
            ),
        )
        assertTrue(
            item.shouldShowPlaybackVideo(
                watchVideoInsteadOfPlayingAudio = true,
                playYouTubeFallbackVideo = false,
            ),
        )
    }

    @Test
    fun `youtube fallback video follows fallback video setting`() {
        val item = mediaItem("${MERGING_DATA_TYPE.SONG}|${MERGING_DATA_TYPE.YOUTUBE_FALLBACK_VIDEO}")

        assertFalse(
            item.shouldShowPlaybackVideo(
                watchVideoInsteadOfPlayingAudio = true,
                playYouTubeFallbackVideo = false,
            ),
        )
        assertTrue(
            item.shouldShowPlaybackVideo(
                watchVideoInsteadOfPlayingAudio = false,
                playYouTubeFallbackVideo = true,
            ),
        )
    }

    @Test
    fun `songs do not show playback video`() {
        val item = mediaItem(MERGING_DATA_TYPE.SONG)

        assertFalse(
            item.shouldShowPlaybackVideo(
                watchVideoInsteadOfPlayingAudio = true,
                playYouTubeFallbackVideo = true,
            ),
        )
    }

    private fun mediaItem(description: String) =
        GenericMediaItem(
            mediaId = "video-id",
            uri = "video-id",
            metadata =
                GenericMediaMetadata(
                    title = "Title",
                    description = description,
                ),
        )
}
