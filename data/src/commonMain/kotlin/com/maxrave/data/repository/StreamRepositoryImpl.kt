package com.maxrave.data.repository

import com.maxrave.common.MERGING_DATA_TYPE
import com.maxrave.common.QUALITY
import com.maxrave.common.VIDEO_QUALITY
import com.maxrave.data.db.datasource.LocalDataSource
import com.maxrave.data.mapping.toSponsorSkipSegments
import com.maxrave.data.mapping.toTrack
import com.maxrave.domain.data.entities.NewFormatEntity
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.data.model.mediaService.SponsorSkipSegments
import com.maxrave.domain.extension.isBefore
import com.maxrave.domain.extension.now
import com.maxrave.domain.extension.plusSeconds
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.repository.StreamRepository
import com.maxrave.domain.utils.Resource
import com.maxrave.kotlinytmusicscraper.YouTube
import com.maxrave.kotlinytmusicscraper.models.MediaType
import com.maxrave.kotlinytmusicscraper.models.response.PlayerResponse
import com.maxrave.logger.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val muxedFallbackItags =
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

internal class StreamRepositoryImpl(
    private val localDataSource: LocalDataSource,
    private val youTube: YouTube,
) : StreamRepository {
    /**
     * Scope for fire-and-forget work that must outlive a single getStream() flow
     * (collectors using lastOrNull() block until the flow completes). Used to push
     * the Tidal BPM/key metadata fetch off the playback critical path so a slow
     * Tidal endpoint can't delay stream URL resolution.
     */
    private val backgroundScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override suspend fun insertNewFormat(newFormat: NewFormatEntity) =
        withContext(Dispatchers.IO) {
            localDataSource.insertNewFormat(newFormat)
        }

    override fun getNewFormat(videoId: String): Flow<NewFormatEntity?> = flow { emit(localDataSource.getNewFormat(videoId)) }.flowOn(Dispatchers.Main)

    override suspend fun getFormatFlow(videoId: String) = localDataSource.getNewFormatAsFlow(videoId)

    override suspend fun updateFormat(videoId: String) {
        localDataSource.getNewFormat(videoId)?.let { oldFormat ->
            Logger.w("Stream", "oldFormatExpired: ${oldFormat.expiredTime}")
            Logger.w("Stream", "now: ${now()}")
            Logger.w("Stream", "isExpired: ${oldFormat.expiredTime.isBefore(now())}")
            if (oldFormat.expiredTime.isBefore(now())) {
                youTube
                    .player(videoId)
                    .onSuccess { triple ->
                        val response = triple.second
                        localDataSource.updateNewFormat(
                            oldFormat.copy(
                                expiredTime = now().plusSeconds(response.streamingData?.expiresInSeconds?.toLong() ?: 0L),
                                playbackTrackingVideostatsPlaybackUrl =
                                    response.playbackTracking?.videostatsPlaybackUrl?.baseUrl?.replace(
                                        "https://s.youtube.com",
                                        "https://music.youtube.com",
                                    ),
                                playbackTrackingAtrUrl =
                                    response.playbackTracking?.atrUrl?.baseUrl?.replace(
                                        "https://s.youtube.com",
                                        "https://music.youtube.com",
                                    ),
                                playbackTrackingVideostatsWatchtimeUrl =
                                    response.playbackTracking?.videostatsWatchtimeUrl?.baseUrl?.replace(
                                        "https://s.youtube.com",
                                        "https://music.youtube.com",
                                    ),
                                cpn = triple.first,
                            ),
                        )
                        Logger.w("UpdateFormat", "Updated format for $videoId")
                    }.onFailure { throwable ->
                        Logger.e("UpdateFormat", "Error: ${throwable.message}")
                    }
            }
        }
    }

    override fun getStream(
        dataStoreManager: DataStoreManager,
        videoId: String,
        isDownloading: Boolean,
        isVideo: Boolean,
        muxed: Boolean,
        playFallbackVideo: Boolean,
    ): Flow<String?> =
        flow {
            val itag =
                if (isDownloading) {
                    QUALITY.itags.getOrNull(QUALITY.items.indexOf(dataStoreManager.downloadQuality.first()))
                } else {
                    QUALITY.itags.getOrNull(QUALITY.items.indexOf(dataStoreManager.quality.first()))
                }
            val videoItag =
                if (!muxed || playFallbackVideo) {
                    VIDEO_QUALITY.itags.getOrNull(
                        VIDEO_QUALITY.items.indexOf(
                            if (isDownloading) {
                                dataStoreManager.videoDownloadQuality.first()
                            } else {
                                dataStoreManager.videoQuality.first()
                            },
                        ),
                    )
                        ?: 134
                } else {
                    18
                }
            // 134, 136, 137
            youTube
                .player(videoId, noLogIn = muxed)
                .onSuccess { data ->
                    val response = data.second
                    if (data.third == MediaType.Song) {
                        Logger.w(
                            "Stream",
                            "response: is SONG",
                        )
                    } else {
                        Logger.w("Stream", "response: is VIDEO")
                    }
                    Logger.w(
                        "Stream",
                        response.streamingData
                            ?.formats
                            ?.map { it.itag }
                            .toString() + " " +
                            response.streamingData
                                ?.adaptiveFormats
                                ?.map { it.itag }
                                .toString(),
                    )
                    val formatList = mutableListOf<PlayerResponse.StreamingData.Format>()
                    formatList.addAll(
                        response.streamingData?.formats?.filter { it.url.isNullOrEmpty().not() } ?: emptyList(),
                    )
                    formatList.addAll(
                        response.streamingData?.adaptiveFormats?.filter { it.url.isNullOrEmpty().not() }
                            ?: emptyList(),
                    )
                    Logger.w("Stream", "Get stream for video $isVideo")
                    val videoFormat =
                        selectVideoFormat(
                            formatList = formatList,
                            videoItag = videoItag,
                            isManifestUrl = youTube::isManifestUrl,
                        )
                    val audioFormat =
                        selectAudioFormat(
                            formatList = formatList,
                            audioItag = itag,
                        )
                    val format =
                        selectPlaybackFormat(
                            formatList = formatList,
                            isVideo = isVideo,
                            muxed = muxed,
                            playFallbackVideo = playFallbackVideo,
                            // Only prefer the muxed (audio+video) fallback ahead of other
                            // pure-audio streams when we are actually in a video playback
                            // context. For audio-only playback (isVideo=false, muxed=false)
                            // a muxed 360p stream means downloading the video track too —
                            // wasteful bandwidth that stalls buffering when the requested
                            // audio itag is missing. Prefer any pure-audio stream instead.
                            preferMuxedFallbackBeforeOtherAudio = data.third == MediaType.Video && (isVideo || muxed),
                            audioItag = itag,
                            videoItag = videoItag,
                            isManifestUrl = youTube::isManifestUrl,
                        )
                    val selectedUrl = format?.toPlaybackUrl(cpn = data.first, youTube = youTube)
                    Logger.w("Stream", "Selected hls ${response.streamingData?.hlsManifestUrl}")
                    Logger.w("Stream", "format: $format")
                    Logger.d("Stream", "expireInSeconds ${response.streamingData?.expiresInSeconds}")
                    Logger.w("Stream", "expired at ${now().plusSeconds(response.streamingData?.expiresInSeconds?.toLong() ?: 0L)}")
                    val durationSecond = response.videoDetails?.lengthSeconds?.toIntOrNull()
                    val cachedUrls =
                        cachedPlaybackUrls(
                            selectedFormat = format,
                            videoFormat = videoFormat,
                            audioFormat = audioFormat,
                            muxed = muxed,
                            playFallbackVideo = playFallbackVideo,
                            cpn = data.first,
                            isManifestUrl = youTube::isManifestUrl,
                        )
                    val baseEntity =
                        NewFormatEntity(
                            videoId = if (!muxed && VIDEO_QUALITY.itags.contains(format?.itag)) "${MERGING_DATA_TYPE.VIDEO}$videoId" else videoId,
                            itag = format?.itag ?: itag ?: 141,
                            mimeType =
                                Regex("""([^;]+);\s*codecs=["']([^"']+)["']""")
                                    .find(
                                        format?.mimeType ?: "",
                                    )?.groupValues
                                    ?.getOrNull(1) ?: format?.mimeType ?: "",
                            codecs =
                                Regex("""([^;]+);\s*codecs=["']([^"']+)["']""")
                                    .find(
                                        format?.mimeType ?: "",
                                    )?.groupValues
                                    ?.getOrNull(2) ?: format?.mimeType ?: "",
                            bitrate = format?.bitrate,
                            sampleRate = format?.audioSampleRate,
                            contentLength = format?.contentLength,
                            loudnessDb =
                                response.playerConfig
                                    ?.audioConfig
                                    ?.loudnessDb
                                    ?.toFloat(),
                            lengthSeconds = response.videoDetails?.lengthSeconds?.toInt(),
                            playbackTrackingVideostatsPlaybackUrl =
                                response.playbackTracking?.videostatsPlaybackUrl?.baseUrl?.replace(
                                    "https://s.youtube.com",
                                    "https://music.youtube.com",
                                ),
                            playbackTrackingAtrUrl =
                                response.playbackTracking?.atrUrl?.baseUrl?.replace(
                                    "https://s.youtube.com",
                                    "https://music.youtube.com",
                                ),
                            playbackTrackingVideostatsWatchtimeUrl =
                                response.playbackTracking?.videostatsWatchtimeUrl?.baseUrl?.replace(
                                    "https://s.youtube.com",
                                    "https://music.youtube.com",
                                ),
                            cpn = data.first,
                            expiredTime = now().plusSeconds(response.streamingData?.expiresInSeconds?.toLong() ?: 0L),
                            audioUrl = cachedUrls.audioUrl,
                            videoUrl = cachedUrls.videoUrl,
                            bpm = null,
                            musicKey = null,
                            keyScale = null,
                        )
                    // Insert the format (URLs cached for next playback) and emit the
                    // stream URL BEFORE any Tidal metadata work. Collectors using
                    // lastOrNull() only unblock once this flow returns, so the Tidal
                    // fetch must run off this flow entirely (backgroundScope below).
                    insertNewFormat(baseEntity)
                    emit(selectedUrl)
                    // Backfill Tidal BPM/key off the playback critical path. This
                    // metadata is for AI/display only; resolving it synchronously
                    // above added a variable multi-second network call before every
                    // song's URL was emitted (and before VLC/ExoPlayer could start).
                    if (!isVideo && durationSecond != null && data.third == MediaType.Song) {
                        backgroundScope.launch {
                            val metadataEndpoint = youTube.getTidalEndpoints().metadataUrl
                            if (metadataEndpoint == null) {
                                Logger.d("Stream", "No working Tidal endpoint, skipping metadata fetch")
                                return@launch
                            }
                            val title = response.videoDetails?.title ?: ""
                            val author = response.videoDetails?.author ?: ""
                            val q =
                                "$title $author"
                                    .replace(
                                        Regex("\\((feat\\.|ft.|cùng với|con|mukana|com|avec|合作音乐人: ) "),
                                        " ",
                                    ).replace(
                                        Regex("( và | & | и | e | und |, |和| dan)"),
                                        " ",
                                    ).replace("  ", " ")
                                    .replace(Regex("([()])"), "")
                                    .replace(".", " ")
                                    .replace("  ", " ")
                            Logger.d("Stream", "Search Tidal metadata for: $q (endpoint=$metadataEndpoint)")
                            youTube
                                .searchTidalMetadata(metadataEndpoint, q, durationSecond)
                                .onSuccess { metadata ->
                                    Logger.w("Stream", "Tidal metadata backfilled: $metadata")
                                    localDataSource.updateNewFormat(
                                        baseEntity.copy(
                                            bpm = metadata.bpm,
                                            musicKey = metadata.musicKey,
                                            keyScale = metadata.keyScale,
                                        ),
                                    )
                                }.onFailure {
                                    Logger.e("Stream", "Tidal metadata error: ${it.message}", it)
                                }
                        }
                    }
                }.onFailure {
                    it.printStackTrace()
                    Logger.e("Stream", "Error: ${it.message}")
                    emit(null)
                }
        }.flowOn(Dispatchers.IO)

    override fun initPlayback(
        playback: String,
        atr: String,
        watchTime: String,
        cpn: String,
        playlistId: String?,
    ): Flow<Pair<Int, Float>> =
        flow {
            youTube
                .initPlayback(playback, atr, watchTime, cpn, playlistId)
                .onSuccess { response ->
                    emit(response)
                }.onFailure {
                    Logger.e("InitPlayback", "Error: ${it.message}")
                    emit(Pair(0, 0f))
                }
        }.flowOn(Dispatchers.IO)

    override fun updateWatchTimeFull(
        watchTime: String,
        cpn: String,
        playlistId: String?,
    ): Flow<Int> =
        flow {
            runCatching {
                youTube
                    .updateWatchTimeFull(watchTime, cpn, playlistId)
                    .onSuccess { response ->
                        emit(response)
                    }.onFailure {
                        it.printStackTrace()
                        emit(0)
                    }
            }
        }.flowOn(Dispatchers.IO)

    override fun updateWatchTime(
        playbackTrackingVideostatsWatchtimeUrl: String,
        watchTimeList: ArrayList<Float>,
        cpn: String,
        playlistId: String?,
    ): Flow<Int> =
        flow {
            runCatching {
                youTube
                    .updateWatchTime(
                        playbackTrackingVideostatsWatchtimeUrl,
                        watchTimeList,
                        cpn,
                        playlistId,
                    ).onSuccess { response ->
                        emit(response)
                    }.onFailure {
                        it.printStackTrace()
                        emit(0)
                    }
            }
        }.flowOn(Dispatchers.IO)

    override fun getSkipSegments(videoId: String): Flow<Resource<List<SponsorSkipSegments>>> =
        flow {
            youTube
                .getSkipSegments(videoId)
                .onSuccess { data ->
                    emit(Resource.Success(data.map { it.toSponsorSkipSegments() }))
                }.onFailure {
                    emit(Resource.Error(it.message ?: "Unknown error"))
                }
        }.flowOn(Dispatchers.IO)

    override fun getFullMetadata(videoId: String): Flow<Resource<Track>> =
        flow {
            Logger.w("getFullMetadata", "videoId: $videoId")
            youTube
                .getFullMetadata(videoId)
                .onSuccess {
                    emit(Resource.Success(it.toTrack()))
                }.onFailure {
                    Logger.e("getFullMetadata", "Error: ${it.message}")
                    emit(Resource.Error(it.message ?: "Unknown error"))
                }
        }.flowOn(Dispatchers.IO)

    override fun is403Url(url: String) = flow { emit(youTube.is403Url(url)) }.flowOn(Dispatchers.IO)

    override suspend fun invalidateFormat(videoId: String) {
        withContext(Dispatchers.IO) {
            localDataSource.getNewFormat(videoId)?.let { format ->
                Logger.d("Stream", "Invalidating cached format for $videoId")
                localDataSource.updateNewFormat(
                    format.copy(expiredTime = now().plusSeconds(-1)),
                )
            }
        }
    }
}

internal data class CachedPlaybackUrls(
    val audioUrl: String?,
    val videoUrl: String?,
)

internal fun selectPlaybackFormat(
    formatList: List<PlayerResponse.StreamingData.Format>,
    isVideo: Boolean,
    muxed: Boolean,
    playFallbackVideo: Boolean,
    preferMuxedFallbackBeforeOtherAudio: Boolean = false,
    audioItag: Int?,
    videoItag: Int,
    isManifestUrl: (String) -> Boolean,
): PlayerResponse.StreamingData.Format? {
    val videoFormat =
        selectVideoFormat(
            formatList = formatList,
            videoItag = videoItag,
            isManifestUrl = isManifestUrl,
        )
    val audioFormat =
        selectAudioFormat(
            formatList = formatList,
            audioItag = audioItag,
            preferMuxedFallbackBeforeOtherAudio = preferMuxedFallbackBeforeOtherAudio,
        )

    if (muxed) {
        val muxedFallbackFormat = selectMuxedFallbackFormat(formatList)
        if (!playFallbackVideo) {
            return formatList.findPlayable { it.itag == videoItag } ?: muxedFallbackFormat
        }

        val manifestFallback =
            formatList
                .filter { format ->
                    val url = format.url
                    url != null && isManifestUrl(url)
                }.maxByOrNull { it.width ?: 0 }

        return formatList.findDirectPlayable(isManifestUrl) { it.itag == videoItag }
            ?: formatList.findPlayable { it.itag == videoItag }
            ?: videoFormat?.takeUnless { it.url?.let(isManifestUrl) == true }
            ?: muxedFallbackFormat
            ?: videoFormat
            ?: manifestFallback
    }

    return if (isVideo) {
        videoFormat
    } else {
        audioFormat
    } ?: formatList.lastOrNull { it.hasPlayableUrl() }
}

internal fun cachedPlaybackUrls(
    selectedFormat: PlayerResponse.StreamingData.Format?,
    videoFormat: PlayerResponse.StreamingData.Format?,
    audioFormat: PlayerResponse.StreamingData.Format? = null,
    muxed: Boolean,
    playFallbackVideo: Boolean = false,
    cpn: String? = null,
    isManifestUrl: (String) -> Boolean = { false },
): CachedPlaybackUrls {
    val selectedUrl = selectedFormat?.toCleanPlaybackUrl(cpn, isManifestUrl)
    val audioUrl = audioFormat?.toCleanPlaybackUrl(cpn, isManifestUrl)
    val videoUrl = videoFormat?.toCleanPlaybackUrl(cpn, isManifestUrl)
    val selectedIsMuxedFallback = selectedFormat?.itag in muxedFallbackItags
    val selectedIsVideoOnly = selectedFormat?.isAudio == false && !selectedIsMuxedFallback

    if (muxed && playFallbackVideo && selectedIsVideoOnly) {
        return CachedPlaybackUrls(
            audioUrl = audioUrl,
            videoUrl = selectedUrl,
        )
    }

    return CachedPlaybackUrls(
        audioUrl = selectedUrl,
        videoUrl = if (muxed || selectedIsMuxedFallback) selectedUrl else videoUrl,
    )
}

private fun PlayerResponse.StreamingData.Format.toCleanPlaybackUrl(
    cpn: String?,
    isManifestUrl: (String) -> Boolean,
): String? {
    val sourceUrl = url ?: return null
    // Never cache HLS/DASH manifest URLs. The cached-format policy
    // (isUsableCachedFormatForPlayback) rejects manifest URLs, so a cached
    // manifest is always discarded and forces a full re-extraction on every
    // play — the cause of the slow reloads for YouTubeFallbackVideo tracks that
    // only expose HLS streams. Returning null keeps the cache entry free of a
    // poison URL; the live playback URL (toPlaybackUrl) is unaffected.
    if (isManifestUrl(sourceUrl)) return null
    return appendPlaybackQueryParameters(
        sourceUrl = sourceUrl,
        cpn = cpn,
        isManifestUrl = isManifestUrl(sourceUrl),
        contentLength = contentLength,
    )
}

private fun selectVideoFormat(
    formatList: List<PlayerResponse.StreamingData.Format>,
    videoItag: Int,
    isManifestUrl: (String) -> Boolean,
): PlayerResponse.StreamingData.Format? =
    formatList.findDirectPlayable(isManifestUrl) { it.itag == videoItag }
        ?: formatList.findPlayable { it.itag == videoItag }
        ?: formatList.findDirectPlayable(isManifestUrl) { it.itag == 136 }
        ?: formatList.findPlayable { it.itag == 136 }
        ?: formatList.findDirectPlayable(isManifestUrl) { it.itag == 134 }
        ?: formatList.findPlayable { it.itag == 134 }
        ?: formatList.findDirectPlayable(isManifestUrl) { !it.isAudio }
        ?: formatList.findPlayable { !it.isAudio }

private fun selectAudioFormat(
    formatList: List<PlayerResponse.StreamingData.Format>,
    audioItag: Int?,
    preferMuxedFallbackBeforeOtherAudio: Boolean = false,
): PlayerResponse.StreamingData.Format? =
    formatList.findPlayable { it.itag == audioItag }
        ?: if (audioItag == 774) {
            formatList.findPlayable { it.itag == 141 }
                ?: if (preferMuxedFallbackBeforeOtherAudio) selectMuxedFallbackFormat(formatList) else null
        } else {
            if (preferMuxedFallbackBeforeOtherAudio) {
                selectMuxedFallbackFormat(formatList) ?: formatList.findPlayable { it.isAudio }
            } else {
                formatList.findPlayable { it.isAudio }
            }
        }
        ?: selectMuxedFallbackFormat(formatList)

private fun selectMuxedFallbackFormat(formatList: List<PlayerResponse.StreamingData.Format>): PlayerResponse.StreamingData.Format? =
    formatList.findPlayable { it.itag == 18 }
        ?: formatList.findPlayable { it.itag == 22 }
        ?: formatList.findPlayable { it.itag in muxedFallbackItags }

private fun List<PlayerResponse.StreamingData.Format>.findDirectPlayable(
    isManifestUrl: (String) -> Boolean,
    predicate: (PlayerResponse.StreamingData.Format) -> Boolean,
): PlayerResponse.StreamingData.Format? =
    find { format ->
        val url = format.url
        predicate(format) && !url.isNullOrEmpty() && !isManifestUrl(url)
    }

private fun List<PlayerResponse.StreamingData.Format>.findPlayable(
    predicate: (PlayerResponse.StreamingData.Format) -> Boolean,
): PlayerResponse.StreamingData.Format? =
    find { format -> predicate(format) && format.hasPlayableUrl() }

private fun PlayerResponse.StreamingData.Format.hasPlayableUrl(): Boolean = !url.isNullOrEmpty()

private fun PlayerResponse.StreamingData.Format.toPlaybackUrl(
    cpn: String?,
    youTube: YouTube,
): String? {
    val sourceUrl = url ?: return null
    return appendPlaybackQueryParameters(
        sourceUrl = sourceUrl,
        cpn = cpn,
        isManifestUrl = youTube.isManifestUrl(sourceUrl),
        contentLength = contentLength,
    )
}

internal fun appendPlaybackQueryParameters(
    sourceUrl: String,
    @Suppress("UNUSED_PARAMETER")
    cpn: String?,
    isManifestUrl: Boolean,
    @Suppress("UNUSED_PARAMETER")
    contentLength: Long?,
): String {
    if (isManifestUrl) return sourceUrl
    return sourceUrl.withoutPlaybackQueryParameters("range")
}

private fun String.withoutPlaybackQueryParameters(vararg names: String): String {
    val queryStart = indexOf('?')
    if (queryStart < 0) return this
    val fragmentIndex = indexOf('#')
    val fragmentStart = fragmentIndex.takeIf { it >= 0 } ?: length
    val query = substring(queryStart + 1, fragmentStart)
    if (query.isEmpty()) return this

    val removeNames = names.toSet()
    val retainedParameters =
        query.split('&').filterNot { parameter ->
            parameter.substringBefore('=') in removeNames
        }
    val baseUrl = substring(0, queryStart)
    val fragment = if (fragmentIndex >= 0) substring(fragmentIndex) else ""

    return if (retainedParameters.isEmpty()) {
        baseUrl + fragment
    } else {
        "$baseUrl?${retainedParameters.joinToString("&")}$fragment"
    }
}
