package com.maxrave.kotlinytmusicscraper.extractor

import com.maxrave.kotlinytmusicscraper.models.YouTubeClient
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.IOException
import java.net.Proxy
import java.util.concurrent.TimeUnit

private val REQUIRED_AUDIO_ITAGS = setOf(140, 250, 251, 774, 141)
private val REQUIRED_VIDEO_ITAGS = setOf(137, 136, 134)
private val FALLBACK_MUXED_ITAGS =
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

internal fun List<Pair<Int, String>>.hasRequiredAudioVideoItags(): Boolean {
    val itags = this.mapTo(HashSet()) { it.first }
    val hasAudio = REQUIRED_AUDIO_ITAGS.any { it in itags }
    val hasVideo = REQUIRED_VIDEO_ITAGS.any { it in itags }
    return hasAudio && hasVideo
}

internal fun List<Pair<Int, String>>.hasMuxedFallbackItags(): Boolean {
    val itags = this.mapTo(HashSet()) { it.first }
    return FALLBACK_MUXED_ITAGS.any { it in itags }
}

internal fun List<Pair<Int, String>>.hasRequiredItags(): Boolean = hasRequiredAudioVideoItags() || hasMuxedFallbackItags()

internal fun List<Pair<Int, String>>.withBravePipeFallback(bravePipeStreams: List<Pair<Int, String>>): List<Pair<Int, String>> =
    bravePipeStreams.ifEmpty {
        takeIf { it.hasRequiredItags() }.orEmpty()
    }

internal fun List<Pair<Int, String>>.hasReachableRequiredItags(isReachable: (String) -> Boolean): Boolean {
    var hasAudio = false
    var hasVideo = false
    for ((itag, url) in filterRequiredHealthCheckCandidates()) {
        if (url.isBlank() || !isReachable(url)) continue
        if (itag in FALLBACK_MUXED_ITAGS) return true
        if (itag in REQUIRED_AUDIO_ITAGS) hasAudio = true
        if (itag in REQUIRED_VIDEO_ITAGS) hasVideo = true
        if (hasAudio && hasVideo) return true
    }
    return false
}

internal fun List<Pair<Int, String>>.withoutUnreachableRequiredStreams(isReachable: (String) -> Boolean): List<Pair<Int, String>> {
    val reachabilityByUrl = mutableMapOf<String, Boolean>()
    return filter { (itag, url) ->
        if (!itag.needsRequiredHealthCheck()) {
            true
        } else {
            url.isNotBlank() &&
                reachabilityByUrl.getOrPut(url) {
                    isReachable(url)
                }
        }
    }
}

internal fun List<Pair<Int, String>>.selectReachablePipePipeStreams(
    bravePipeStreams: List<Pair<Int, String>>,
    isReachable: (String) -> Boolean,
): List<Pair<Int, String>> {
    val reachablePipePipeStreams = withoutUnreachableRequiredStreams(isReachable)
    val reachableBravePipeStreams = bravePipeStreams.withoutUnreachableRequiredStreams(isReachable)
    return reachablePipePipeStreams.selectReachablePipePipeStreams(
        bravePipeStreams = reachableBravePipeStreams,
        pipePipeHasReachableRequiredItags = reachablePipePipeStreams.hasRequiredItags(),
    )
}

internal fun List<Pair<Int, String>>.selectReachablePipePipeStreams(
    bravePipeStreams: List<Pair<Int, String>>,
    pipePipeHasReachableRequiredItags: Boolean,
): List<Pair<Int, String>> =
    if (hasRequiredItags() && pipePipeHasReachableRequiredItags) {
        this
    } else {
        withBravePipeFallback(bravePipeStreams)
    }

private fun List<Pair<Int, String>>.filterRequiredHealthCheckCandidates(): List<Pair<Int, String>> =
    filter { (itag, _) -> itag.needsRequiredHealthCheck() }

private fun Int.needsRequiredHealthCheck(): Boolean =
    this in REQUIRED_AUDIO_ITAGS || this in REQUIRED_VIDEO_ITAGS || this in FALLBACK_MUXED_ITAGS

private val streamHealthCheckClient: OkHttpClient by lazy {
    OkHttpClient
        .Builder()
        .callTimeout(5, TimeUnit.SECONDS)
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()
}

internal fun headCheckStreamUrl(
    url: String,
    cookie: String? = null,
): Boolean =
    runCatching {
        val request =
            okhttp3.Request
                .Builder()
                .get()
                .url(url)
                .header("User-Agent", YouTubeClient.USER_AGENT_WEB)
                .header("Range", "bytes=0-")
                .apply {
                    cookie?.takeIf { it.isNotBlank() }?.let { header("Cookie", it) }
                }
                .build()
        streamHealthCheckClient.newCall(request).execute().use { response ->
            response.code in 200..399
        }
    }.getOrDefault(false)

class BraveNewPipeDownloaderImpl(
    proxy: Proxy?,
) : Downloader() {
    @Volatile
    private var cookie: String? = null

    private val client =
        OkHttpClient
            .Builder()
            .proxy(proxy)
            .build()

    fun logIn(cookie: String?) {
        this.cookie = cookie
    }

    @Throws(IOException::class, ReCaptchaException::class)
    override fun execute(request: Request): Response {
        val httpMethod = request.httpMethod()
        val url = request.url()
        val headers = request.headers()
        val dataToSend = request.dataToSend()

        val requestBuilder =
            okhttp3.Request
                .Builder()
                .method(httpMethod, dataToSend?.toRequestBody())
                .url(url)
                .addHeader("User-Agent", YouTubeClient.USER_AGENT_WEB)

        headers.forEach { (headerName, headerValueList) ->
            if (headerValueList.size > 1) {
                requestBuilder.removeHeader(headerName)
                headerValueList.forEach { headerValue ->
                    requestBuilder.addHeader(headerName, headerValue)
                }
            } else if (headerValueList.size == 1) {
                requestBuilder.header(headerName, headerValueList[0])
            }
        }
        cookie?.takeIf { it.isNotBlank() }?.let { requestBuilder.header("Cookie", it) }

        val response = client.newCall(requestBuilder.build()).execute()

        if (response.code == 429) {
            response.close()

            throw ReCaptchaException("reCaptcha Challenge requested", url)
        }

        val responseBodyToReturn = response.body?.string()

        val latestUrl = response.request.url.toString()
        return Response(response.code, response.message, response.headers.toMultimap(), responseBodyToReturn, latestUrl)
    }
}
