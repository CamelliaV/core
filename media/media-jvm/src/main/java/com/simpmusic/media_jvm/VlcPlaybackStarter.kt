package com.simpmusic.media_jvm

import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.embedded.EmbeddedMediaPlayer

fun playEmbeddedVlcVideo(
    mediaPlayer: MediaPlayer,
    url: String,
) {
    startEmbeddedVlcVideo(VlcjMediaControls(mediaPlayer), url)
}

internal fun startEmbeddedVlcVideo(
    controls: VlcMediaControls,
    url: String,
) {
    val source =
        VlcGoogleVideoRangeProxy.rewrite(
            PlayableSource(
                isVideo = true,
                url = url,
            ),
        )
    controls.attachVideoSurface()
    controls.play(
        source.url,
        buildVlcOptions(source),
    )
}

internal interface VlcMediaControls {
    fun attachVideoSurface()

    fun play(url: String, options: Array<String>)

    fun prepare(url: String, options: Array<String>)
}

internal class VlcjMediaControls(
    private val mediaPlayer: MediaPlayer,
) : VlcMediaControls {
    override fun attachVideoSurface() {
        (mediaPlayer as? EmbeddedMediaPlayer)?.videoSurface()?.attachVideoSurface()
    }

    override fun play(url: String, options: Array<String>) {
        mediaPlayer.media().play(url, *options)
    }

    override fun prepare(url: String, options: Array<String>) {
        mediaPlayer.media().prepare(url, *options)
    }
}

internal class VlcPlaybackStarter(
    private val controls: VlcMediaControls,
) {
    fun start(
        url: String,
        options: Array<String>,
        shouldPlay: Boolean,
    ) {
        controls.attachVideoSurface()
        controls.prepare(url, options)
    }
}
