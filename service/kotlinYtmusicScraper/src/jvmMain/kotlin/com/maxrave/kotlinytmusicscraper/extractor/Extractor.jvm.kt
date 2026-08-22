package com.maxrave.kotlinytmusicscraper.extractor

import com.maxrave.kotlinytmusicscraper.models.SongItem
import com.maxrave.kotlinytmusicscraper.models.response.DownloadProgress
import com.maxrave.logger.Logger
import dev.maxrave.pipepipe.extractor.NewPipe
import dev.maxrave.pipepipe.extractor.ServiceList
import dev.maxrave.pipepipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.NewPipe as BraveNewPipe
import org.schabi.newpipe.extractor.ServiceList as BraveServiceList
import org.schabi.newpipe.extractor.stream.StreamInfo as BraveStreamInfo

private const val TAG = "Extractor"

actual class Extractor {
    private var newPipeDownloader = NewPipeDownloaderImpl(proxy = null)
    private var braveNewPipeDownloader = BraveNewPipeDownloaderImpl(proxy = null)

    @Volatile
    private var cookie: String? = null

    actual fun init() {
        NewPipe.init(newPipeDownloader)
        BraveNewPipe.init(braveNewPipeDownloader)
    }

    actual fun logIn(cookie: String?) {
        this.cookie = cookie
        ServiceList.YouTube.tokens = cookie ?: ""
        newPipeDownloader.logIn(cookie)
        braveNewPipeDownloader.logIn(cookie)
    }

    actual fun newPipePlayer(videoId: String): List<Pair<Int, String>> {
        // Memoize stream-URL reachability for the whole extraction. The same URL
        // would otherwise be HEAD-checked up to three times (PipePipe streams,
        // BravePipe streams, then the selected streams), each a 5s timeout.
        val reachabilityCache = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
        val isReachable: (String) -> Boolean = { url ->
            reachabilityCache.getOrPut(url) { headCheckStreamUrl(url, cookie) }
        }
        var pipePipeStreams = emptyList<Pair<Int, String>>()
        var pipePipeHasReachableRequiredItags = false
        try {
            val streamInfo =
                StreamInfo.getInfo(ServiceList.YouTube, "https://music.youtube.com/watch?v=$videoId")
            val streamsList = streamInfo.audioStreams + streamInfo.videoStreams + streamInfo.videoOnlyStreams
            val temp =
                streamsList
                    .mapNotNull {
                        (it.itagItem?.id ?: return@mapNotNull null) to it.content
                    }.toMutableList()
            val manifest = streamInfo.dashMpdUrl.takeIf { !it.isNullOrEmpty() } ?: streamInfo.hlsUrl
            if (!manifest.isNullOrEmpty()) temp.add(96 to manifest)
            val pipeResult = temp.toList()
            val reachablePipeResult = pipeResult.withoutUnreachableRequiredStreams(isReachable)
            pipePipeStreams = reachablePipeResult
            if (!pipeResult.hasRequiredItags()) {
                Logger.d(
                    TAG,
                    "PipePipe missing required itags for $videoId (got=${pipeResult.map { it.first }}), falling back to BravePipe",
                )
            } else if (!reachablePipeResult.hasRequiredItags()) {
                Logger.d(
                    TAG,
                    "PipePipe required stream URL health check failed for $videoId, falling back to BravePipe",
                )
            } else {
                pipePipeHasReachableRequiredItags = true
                return reachablePipeResult
            }
        } catch (e: Throwable) {
            Logger.w(TAG, "PipePipe extractor failed for $videoId: ${e.message}, falling back to BravePipe")
        }

        val braveResult =
            runCatching {
                val streamInfo =
                    BraveStreamInfo.getInfo(BraveServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
                val streamsList = streamInfo.audioStreams + streamInfo.videoStreams + streamInfo.videoOnlyStreams
                val temp =
                    streamsList
                        .mapNotNull {
                            (it.itagItem?.id ?: return@mapNotNull null) to it.content
                        }.toMutableList()
                val manifest = streamInfo.dashMpdUrl.takeIf { !it.isNullOrEmpty() } ?: streamInfo.hlsUrl
                if (!manifest.isNullOrEmpty()) temp.add(96 to manifest)
                temp.toList().withoutUnreachableRequiredStreams(isReachable)
            }.onFailure {
                Logger.w(TAG, "BravePipe extractor failed for $videoId: ${it.message}")
            }.getOrElse { emptyList() }

        val selectedStreams =
            pipePipeStreams.selectReachablePipePipeStreams(
                bravePipeStreams = braveResult,
                pipePipeHasReachableRequiredItags = pipePipeHasReachableRequiredItags,
            )

        if (selectedStreams.hasRequiredItags() && selectedStreams.hasReachableRequiredItags(isReachable)) {
            return selectedStreams
        }

        Logger.d(TAG, "Pipe extractors returned no reachable required streams for $videoId, falling back to yt-dlp")
        val ytDlpStreams = ytDlpPlayer(videoId, cookie)
        if (ytDlpStreams.hasRequiredItags()) {
            return ytDlpStreams
        }

        return selectedStreams.ifEmpty {
            ytDlpStreams
        }
    }

    actual fun mergeAudioVideoDownload(filePath: String): DownloadProgress = DownloadProgress.failed("Not supported on JVM")

    actual fun saveAudioWithThumbnail(
        filePath: String,
        track: SongItem,
    ): DownloadProgress = DownloadProgress.AUDIO_DONE
}
