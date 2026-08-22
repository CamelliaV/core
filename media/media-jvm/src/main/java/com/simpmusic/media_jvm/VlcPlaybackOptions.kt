package com.simpmusic.media_jvm

internal data class PlayableSource(
    val isVideo: Boolean,
    val url: String,
    val audioSlaveUrl: String? = null,
)

// Audio startup buffer. Lower = audio starts sooner (web YT Music starts almost
// instantly). 1000ms keeps enough cushion for typical networks while shaving ~1s
// off every track's time-to-sound. Video keeps a larger buffer (below) since
// video stalls are more disruptive.
internal const val VLC_DEFAULT_NETWORK_CACHING_MS = 1000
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
        // Reconnect on transient HTTP drops. Audio is routed through the local
        // byte-range proxy (VlcGoogleVideoRangeProxy) which forwards to
        // googlevideo; without http-reconnect a mid-stream upstream reset
        // becomes a hard playback error instead of a self-healing rebuffer.
        // (Video already sets this above.)
        options.add(":http-reconnect")
    }
    return options.toTypedArray()
}

internal fun String.isGoogleVideoUrl(): Boolean = contains(".googlevideo.com/") || contains("googlevideo.com/")

// HLS/DASH manifests must be handled by VLC's own demuxer, which parses the
// playlist and fetches each chunk itself. They must NOT be routed through the
// single-file byte-range proxy: that proxy streams the few-hundred-byte
// playlist as if it were raw media, so VLC hits instant EOF and the track ends
// at position 0 (PLAYING -> ENDED). Matches isManifestPlaybackUrl in
// VlcCachedFormatPolicy.
internal fun String.isManifestUrl(): Boolean = contains(".m3u8") || contains(".mpd") || contains("manifest")
