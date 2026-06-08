package com.simpmusic.media_jvm

internal data class PlayableSource(
    val isVideo: Boolean,
    val url: String,
    val audioSlaveUrl: String? = null,
)

internal const val VLC_DEFAULT_NETWORK_CACHING_MS = 2000
internal const val VLC_VIDEO_NETWORK_CACHING_MS = 3000
internal const val DEFAULT_MAX_PRECACHE_COUNT = 1
internal const val YOUTUBE_WEB_USER_AGENT =
    "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36"
internal const val YOUTUBE_MUSIC_REFERRER = "https://music.youtube.com/"

internal fun buildVlcFactoryArgs(): List<String> =
    listOf(
        "--no-video-title-show",
        "--quiet",
        "--no-metadata-network-access",
        "--network-caching=$VLC_DEFAULT_NETWORK_CACHING_MS",
    )

internal fun buildVlcOptions(source: PlayableSource): Array<String> {
    val options = mutableListOf<String>()
    if (source.url.isGoogleVideoUrl() || source.audioSlaveUrl?.isGoogleVideoUrl() == true) {
        options.add(":http-user-agent=$YOUTUBE_WEB_USER_AGENT")
        options.add(":http-referrer=$YOUTUBE_MUSIC_REFERRER")
    }
    if (source.audioSlaveUrl != null) {
        options.add(":input-slave=${source.audioSlaveUrl}")
    }
    if (source.isVideo) {
        options.add(":network-caching=$VLC_VIDEO_NETWORK_CACHING_MS")
        options.add(":http-reconnect")
    } else {
        // Audio mode may still receive a muxed video container from YouTube.
        // Keep VLC from creating an unmanaged native video window.
        options.add(":no-video")
    }
    return options.toTypedArray()
}

internal fun String.isGoogleVideoUrl(): Boolean = contains(".googlevideo.com/") || contains("googlevideo.com/")
