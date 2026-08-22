package com.maxrave.data.repository

import com.maxrave.kotlinytmusicscraper.models.Artist
import com.maxrave.kotlinytmusicscraper.models.Thumbnail
import com.maxrave.kotlinytmusicscraper.models.Thumbnails
import com.maxrave.kotlinytmusicscraper.models.VideoItem
import com.maxrave.kotlinytmusicscraper.pages.BrowseResult
import kotlin.test.Test
import kotlin.test.assertEquals

class ArtistRepositoryImplTest {
    @Test
    fun artistVideoBrowseResultFlattensVideoItemsIntoTracks() {
        val result =
            BrowseResult(
                title = "Videos",
                items =
                    listOf(
                        BrowseResult.Item(
                            title = "Artist videos",
                            items =
                                listOf(
                                    VideoItem(
                                        id = "video-id",
                                        title = "Video",
                                        thumbnail = "https://example.com/video.jpg",
                                        thumbnails =
                                            Thumbnails(
                                                listOf(
                                                    Thumbnail(
                                                        url = "https://example.com/video.jpg",
                                                        width = 320,
                                                        height = 180,
                                                    ),
                                                ),
                                            ),
                                        artists = listOf(Artist(name = "Artist", id = "UCartist")),
                                    ),
                                ),
                        ),
                    ),
            )

        val parsed = parseArtistVideoBrowseResult(result)

        assertEquals("Videos", parsed?.first)
        assertEquals(listOf("video-id"), parsed?.second?.map { it.videoId })
        assertEquals("Video", parsed?.second?.firstOrNull()?.title)
    }

    @Test
    fun artistVideoBrowseResultUsesSingleThumbnailWhenThumbnailListIsMissing() {
        val result =
            BrowseResult(
                title = "Videos",
                items =
                    listOf(
                        BrowseResult.Item(
                            title = "Artist videos",
                            items =
                                listOf(
                                    VideoItem(
                                        id = "video-id",
                                        title = "Video",
                                        thumbnail = "https://example.com/single-video.jpg",
                                        thumbnails = null,
                                        artists = listOf(Artist(name = "Artist", id = "UCartist")),
                                    ),
                                ),
                        ),
                    ),
            )

        val parsed = parseArtistVideoBrowseResult(result)

        assertEquals(
            "https://example.com/single-video.jpg",
            parsed?.second?.firstOrNull()?.thumbnails?.firstOrNull()?.url,
        )
    }
}
