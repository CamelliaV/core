package com.maxrave.domain.manager

import kotlin.math.roundToInt

object DesktopUiScale {
    const val DEFAULT = 1.5f
    const val MIN = 0.75f
    const val MAX = 2.5f

    val PRESETS: List<Float> = listOf(0.75f, 1.0f, 1.25f, DEFAULT, 1.75f, 2.0f, MAX)

    fun normalize(scale: Float): Float =
        if (scale.isFinite()) {
            scale.coerceIn(MIN, MAX)
        } else {
            DEFAULT
        }

    fun parse(value: String?): Float? {
        val text = value?.trim() ?: return null
        val hasPercentSuffix = text.endsWith("%")
        val raw = text.removeSuffix("%").trim()
        val number = raw.toFloatOrNull() ?: return null
        if (!number.isFinite() || number <= 0f) return null

        val scale =
            if (hasPercentSuffix || number >= 10f) {
                number / 100f
            } else {
                number
            }

        return normalize(scale)
    }

    fun format(scale: Float): String = "${(normalize(scale) * 100).roundToInt()}%"
}
