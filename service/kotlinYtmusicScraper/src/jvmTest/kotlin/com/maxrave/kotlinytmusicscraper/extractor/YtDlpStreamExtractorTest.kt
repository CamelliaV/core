package com.maxrave.kotlinytmusicscraper.extractor

import java.nio.file.Files
import kotlin.io.path.readLines
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class YtDlpStreamExtractorTest {
    @Test
    fun writesCookieHeaderAsNetscapeCookieFile() {
        val cookieFile = Files.createTempFile("simpmusic-ytdlp-cookies", ".txt")
        try {
            writeNetscapeCookiesFromHeader(
                cookieHeader = "LOGIN_INFO=login-value; __Secure-3PSID=secure-value; PREF=f6=40000000",
                cookieFile = cookieFile,
            )

            val lines = cookieFile.readLines()

            assertEquals("# Netscape HTTP Cookie File", lines.first())
            assertTrue(lines.any { it == ".youtube.com\tTRUE\t/\tTRUE\t0\tLOGIN_INFO\tlogin-value" })
            assertTrue(lines.any { it == ".google.com\tTRUE\t/\tTRUE\t0\tLOGIN_INFO\tlogin-value" })
            assertTrue(lines.any { it == ".youtube.com\tTRUE\t/\tTRUE\t0\t__Secure-3PSID\tsecure-value" })
            assertTrue(lines.any { it == ".youtube.com\tTRUE\t/\tTRUE\t0\tPREF\tf6=40000000" })
        } finally {
            Files.deleteIfExists(cookieFile)
        }
    }

    @Test
    fun parsesNumericFormatUrlsFromYtDlpJson() {
        val streams =
            parseYtDlpStreamUrls(
                """
                {
                  "id": "video-id",
                  "formats": [
                    {"format_id": "sb0", "url": "https://example.com/storyboard"},
                    {"format_id": "251", "url": "https://example.com/audio.webm"},
                    {"format_id": "93", "url": "https://example.com/360p.m3u8"},
                    {"format_id": "137", "url": ""}
                  ]
                }
                """.trimIndent(),
            )

        assertEquals(
            listOf(
                251 to "https://example.com/audio.webm",
                93 to "https://example.com/360p.m3u8",
            ),
            streams,
        )
    }
}
