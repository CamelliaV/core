package com.maxrave.domain.manager

object DesktopFontFamily {
    const val SYSTEM = "system"
    const val POPPINS = "poppins"
    const val NOTO_SANS = "noto_sans"
    const val NOTO_SANS_SC = "noto_sans_sc"

    const val DEFAULT = NOTO_SANS_SC

    val PRESETS: List<String> = listOf(NOTO_SANS_SC, NOTO_SANS, POPPINS, SYSTEM)

    fun normalize(fontFamily: String?): String =
        fontFamily
            ?.trim()
            ?.takeIf { it in PRESETS }
            ?: DEFAULT

    fun label(fontFamily: String): String =
        when (normalize(fontFamily)) {
            SYSTEM -> "System default"
            POPPINS -> "Poppins"
            NOTO_SANS -> "Noto Sans"
            NOTO_SANS_SC -> "Noto Sans SC"
            else -> "Noto Sans SC"
        }
}
