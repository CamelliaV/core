package com.maxrave.media3.service.mediasourcefactory

import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.maxrave.common.MERGING_DATA_TYPE
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.logger.Logger
import com.maxrave.media3.extension.isYouTubeFallbackVideo
import com.maxrave.media3.extension.shouldShowPlaybackVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

@UnstableApi
internal class MergingMediaSourceFactory(
    private val defaultMediaSourceFactory: DefaultMediaSourceFactory,
    private val dataStoreManager: DataStoreManager,
) : MediaSource.Factory {
    override fun setDrmSessionManagerProvider(drmSessionManagerProvider: DrmSessionManagerProvider): MediaSource.Factory {
        defaultMediaSourceFactory.setDrmSessionManagerProvider(drmSessionManagerProvider)
        return this
    }

    override fun setLoadErrorHandlingPolicy(loadErrorHandlingPolicy: LoadErrorHandlingPolicy): MediaSource.Factory {
        defaultMediaSourceFactory.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
        return this
    }

    override fun getSupportedTypes(): IntArray = defaultMediaSourceFactory.supportedTypes

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        Logger.w("Merging Media Source", mediaItem.mediaMetadata.description.toString())
        val getVideo =
            runBlocking(Dispatchers.IO) {
                mediaItem.shouldShowPlaybackVideo(
                    watchVideoInsteadOfPlayingAudio = dataStoreManager.watchVideoInsteadOfPlayingAudio.first() == DataStoreManager.Values.TRUE,
                    playYouTubeFallbackVideo = dataStoreManager.playYouTubeFallbackVideo.first() == DataStoreManager.Values.TRUE,
                )
            }
        Logger.w("Merging Media Source", getVideo.toString())
        if (getVideo) {
            val videoCacheKey =
                if (mediaItem.isYouTubeFallbackVideo()) {
                    "${MERGING_DATA_TYPE.VIDEO}${MERGING_DATA_TYPE.YOUTUBE_FALLBACK_VIDEO}${mediaItem.mediaId}"
                } else {
                    "${MERGING_DATA_TYPE.VIDEO}${mediaItem.mediaId}"
                }
            val videoItem =
                mediaItem
                    .buildUpon()
                    .setMediaId(videoCacheKey)
                    .setCustomCacheKey(videoCacheKey)
                    .build()
            return MergingMediaSource(
                defaultMediaSourceFactory.createMediaSource(videoItem),
                defaultMediaSourceFactory.createMediaSource(mediaItem),
            )
        } else {
            return defaultMediaSourceFactory.createMediaSource(mediaItem)
        }

//        val default = defaultMediaSourceFactory.createMediaSource(mediaItem.buildUpon().setMediaId("AUDIO-${mediaItem.mediaId}").build())
    }
}
