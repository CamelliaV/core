package com.simpmusic.media_jvm

import java.awt.image.BufferedImage

data class VlcVideoFrame(
    val image: BufferedImage,
    val sequence: Long,
)
