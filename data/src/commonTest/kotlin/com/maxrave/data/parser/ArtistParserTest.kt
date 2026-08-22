package com.maxrave.data.parser

import com.maxrave.domain.data.model.browse.artist.ArtistBrowseEndpoint
import com.maxrave.kotlinytmusicscraper.models.Artist
import com.maxrave.kotlinytmusicscraper.models.ArtistItem
import com.maxrave.kotlinytmusicscraper.models.BrowseEndpoint
import com.maxrave.kotlinytmusicscraper.models.Thumbnail
import com.maxrave.kotlinytmusicscraper.models.Thumbnails
import com.maxrave.kotlinytmusicscraper.models.VideoItem
import com.maxrave.kotlinytmusicscraper.pages.ArtistPage
import com.maxrave.kotlinytmusicscraper.pages.ArtistSection
import kotlin.test.Test
import kotlin.test.assertEquals

class ArtistParserTest {
    @Test
    fun artistVideoMoreEndpointPreservesParams() {
        val page =
            ArtistPage(
                artist =
                    ArtistItem(
                        id = "UCartist",
                        title = "Artist",
                        thumbnail = "https://example.com/w1483/photo.jpg",
                        shuffleEndpoint = null,
                        radioEndpoint = null,
                    ),
                sections =
                    listOf(
                        ArtistSection(
                            title = "Videos",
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
                            moreEndpoint =
                                BrowseEndpoint(
                                    browseId = "UCartist",
                                    params = "video-more-params",
                                ),
                        ),
                    ),
                description = null,
            )

        val artist = parseArtistData(page)

        assertEquals(
            ArtistBrowseEndpoint(
                browseId = "UCartist",
                params = "video-more-params",
            ),
            artist.videoList,
        )
    }
}
