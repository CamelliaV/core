package com.maxrave.kotlinytmusicscraper

import com.maxrave.kotlinytmusicscraper.models.response.PlayerResponse

private const val FALLBACK_EXPIRES_IN_SECONDS = 21_540

private val audioOnlyItags =
    setOf(
        139,
        140,
        141,
        171,
        172,
        249,
        250,
        251,
        256,
        258,
        325,
        328,
        599,
        600,
        774,
    )

private val muxedItags =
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

private val videoDimensionsByItag =
    mapOf(
        133 to (426 to 240),
        134 to (640 to 360),
        135 to (854 to 480),
        136 to (1280 to 720),
        137 to (1920 to 1080),
        160 to (256 to 144),
        242 to (426 to 240),
        243 to (640 to 360),
        244 to (854 to 480),
        247 to (1280 to 720),
        248 to (1920 to 1080),
        271 to (2560 to 1440),
        272 to (3840 to 2160),
        278 to (256 to 144),
        298 to (1280 to 720),
        299 to (1920 to 1080),
        302 to (1280 to 720),
        303 to (1920 to 1080),
        308 to (2560 to 1440),
        313 to (3840 to 2160),
        315 to (3840 to 2160),
        399 to (426 to 240),
        398 to (640 to 360),
        397 to (854 to 480),
        396 to (1280 to 720),
        395 to (1920 to 1080),
        394 to (2560 to 1440),
        571 to (7680 to 4320),
    )

private val probeItagPriority =
    listOf(
        251,
        250,
        249,
        140,
        141,
        774,
        18,
        134,
        243,
        398,
        22,
        135,
        244,
        397,
        136,
        247,
        298,
        302,
        137,
        248,
        299,
        303,
    ).withIndex().associate { (index, itag) -> itag to index }

internal fun PlayerResponse.withPlayableNewPipeStreams(streamsList: List<Pair<Int, String>>): PlayerResponse? {
    val streamsByItag =
        streamsList
            .filter { (_, url) -> url.isNotBlank() }
            .distinctBy { (itag, _) -> itag }
            .associate { (itag, url) -> itag to url }

    if (streamsByItag.isEmpty()) return null

    val existingStreamingData = streamingData
    val updatedFormats =
        existingStreamingData
            ?.formats
            .orEmpty()
            .mapNotNull { format ->
                streamsByItag[format.itag]?.let { url -> format.copy(url = url) }
            }

    val updatedAdaptiveFormats =
        existingStreamingData
            ?.adaptiveFormats
            .orEmpty()
            .mapNotNull { format ->
                streamsByItag[format.itag]?.let { url -> format.copy(url = url) }
            }

    val knownItags = (updatedFormats + updatedAdaptiveFormats).map { it.itag }.toSet()
    val synthesizedFormats =
        streamsByItag
            .filterKeys { it !in knownItags }
            .map { (itag, url) -> formatFromExtractorStream(itag, url) }

    val manifestUrl =
        streamsByItag[96]
            ?: streamsByItag.values.firstOrNull(::isManifestUrl)

    val mergedFormats =
        updatedFormats +
            synthesizedFormats.filter { format ->
                format.url?.let(::isManifestUrl) == true || format.itag in muxedItags
            }
    val mergedAdaptiveFormats =
        updatedAdaptiveFormats +
            synthesizedFormats.filterNot { format ->
                format.url?.let(::isManifestUrl) == true || format.itag in muxedItags
            }

    val playableUrls =
        (mergedFormats + mergedAdaptiveFormats).mapNotNull { it.url } +
            listOfNotNull(manifestUrl)
    if (playableUrls.isEmpty()) return null

    return copy(
        playabilityStatus = PlayerResponse.PlayabilityStatus(status = "OK", reason = null),
        streamingData =
            PlayerResponse.StreamingData(
                hlsManifestUrl = manifestUrl,
                formats = mergedFormats,
                adaptiveFormats = mergedAdaptiveFormats,
                expiresInSeconds = existingStreamingData?.expiresInSeconds ?: FALLBACK_EXPIRES_IN_SECONDS,
                serverAbrStreamingUrl = existingStreamingData?.serverAbrStreamingUrl,
            ),
    )
}

internal fun PlayerResponse.hasPlayableStreamingUrls(): Boolean =
    playabilityStatus.status == "OK" && playableStreamingUrls().isNotEmpty()

internal fun PlayerResponse.playableStreamingUrls(): List<String> =
    (
        streamingData
            ?.adaptiveFormats
            .orEmpty() +
            streamingData
                ?.formats
                .orEmpty()
    ).mapNotNull { format ->
        format.url?.takeIf { it.isNotBlank() }
    } + listOfNotNull(streamingData?.hlsManifestUrl?.takeIf { it.isNotBlank() })

internal fun PlayerResponse.newPipeProbeUrls(): List<String> =
    (
        streamingData
            ?.adaptiveFormats
            .orEmpty() +
            streamingData
                ?.formats
                .orEmpty()
    ).mapNotNull { format ->
        val url = format.url?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        format.itag to url
    }.distinctBy { (_, url) -> url }
        .sortedWith(
            compareBy<Pair<Int, String>>(
                { (_, url) -> isManifestUrl(url) },
                { (itag, _) -> probeItagPriority[itag] ?: Int.MAX_VALUE },
                { (itag, _) -> itag },
            ),
        ).map { (_, url) -> url }

private fun formatFromExtractorStream(
    itag: Int,
    url: String,
): PlayerResponse.StreamingData.Format {
    val isAudioOnly = itag in audioOnlyItags
    val dimensions =
        when {
            isAudioOnly -> null
            itag == 18 -> 640 to 360
            itag == 22 -> 1280 to 720
            itag == 96 -> 1920 to 1080
            else -> videoDimensionsByItag[itag] ?: (1280 to 720)
        }

    return PlayerResponse.StreamingData.Format(
        itag = itag,
        url = url,
        mimeType = "",
        bitrate = 0,
        width = dimensions?.first,
        height = dimensions?.second,
        contentLength = null,
        quality = "",
        fps = null,
        qualityLabel = dimensions?.second?.let { "${it}p" },
        averageBitrate = 0,
        audioQuality = if (isAudioOnly) "" else null,
        approxDurationMs = null,
        audioSampleRate = if (isAudioOnly) 0 else null,
        audioChannels = if (isAudioOnly) 2 else null,
        loudnessDb = null,
        lastModified = 0,
        signatureCipher = null,
    )
}

private fun isManifestUrl(url: String): Boolean = url.contains(".m3u8") || url.contains(".mpd") || url.contains("manifest")
