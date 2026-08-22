package com.maxrave.kotlinytmusicscraper.extractor

import com.maxrave.kotlinytmusicscraper.models.ytdlp.YtdlpVideoInfo
import com.maxrave.logger.Logger
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.io.path.writeText

private const val YTDLP_TAG = "YtDlpStreamExtractor"
// yt-dlp is the last-resort extractor and almost always fails here with YouTube's
// bot challenge (incomplete cookies), so it sits on the failure path before the
// IOS + PO-token fallback runs. A 45s wait per track made failures feel like hangs;
// 15s is enough for a healthy yt-dlp run while bounding the dead-end latency.
private const val YTDLP_TIMEOUT_SECONDS = 15L

private val ytDlpJson =
    Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

internal fun ytDlpPlayer(
    videoId: String,
    cookieHeader: String?,
): List<Pair<Int, String>> {
    var cookieFile: Path? = null
    return try {
        val command =
            mutableListOf(
                "yt-dlp",
                "--skip-download",
                "--quiet",
                "--no-warnings",
                "--dump-single-json",
                "--no-playlist",
            )

        cookieHeader
            ?.takeIf { it.isNotBlank() }
            ?.let { header ->
                cookieFile = Files.createTempFile("simpmusic-ytdlp-cookies", ".txt")
                writeNetscapeCookiesFromHeader(header, cookieFile!!)
                command += listOf("--cookies", cookieFile!!.toString())
            }

        command += "https://www.youtube.com/watch?v=$videoId"

        val result = runYtDlp(command)
        if (!result.finished) {
            Logger.w(YTDLP_TAG, "yt-dlp fallback timed out for $videoId")
            return emptyList()
        }
        if (result.exitCode != 0) {
            Logger.w(YTDLP_TAG, "yt-dlp fallback failed for $videoId: ${result.output.toSafeYtDlpMessage()}")
            return emptyList()
        }

        val streams = parseYtDlpStreamUrls(result.output)
        Logger.d(YTDLP_TAG, "yt-dlp fallback found ${streams.size} URL candidates for $videoId")
        streams
    } catch (e: Exception) {
        Logger.w(YTDLP_TAG, "yt-dlp fallback unavailable for $videoId: ${e.message}")
        emptyList()
    } finally {
        cookieFile?.let { Files.deleteIfExists(it) }
    }
}

internal fun writeNetscapeCookiesFromHeader(
    cookieHeader: String,
    cookieFile: Path,
) {
    val cookies =
        cookieHeader
            .split(';')
            .mapNotNull { rawCookie ->
                val cookie = rawCookie.trim()
                val separatorIndex = cookie.indexOf('=')
                if (separatorIndex <= 0) {
                    null
                } else {
                    val name = cookie.substring(0, separatorIndex).trim()
                    val value = cookie.substring(separatorIndex + 1).trim()
                    if (name.isBlank() || value.isBlank()) null else name to value
                }
            }.distinctBy { (name, _) -> name }

    val lines =
        buildList {
            add("# Netscape HTTP Cookie File")
            cookies.forEach { (name, value) ->
                listOf(".youtube.com", ".google.com").forEach { domain ->
                    add("$domain\tTRUE\t/\tTRUE\t0\t${name.toCookieField()}\t${value.toCookieField()}")
                }
            }
        }
    cookieFile.writeText(lines.joinToString("\n") + "\n")
}

internal fun parseYtDlpStreamUrls(output: String): List<Pair<Int, String>> {
    val json = output.extractJsonObject() ?: return emptyList()
    return ytDlpJson
        .decodeFromString<YtdlpVideoInfo>(json)
        .formats
        .orEmpty()
        .mapNotNull { format ->
            val itag = format?.formatId?.toIntOrNull() ?: return@mapNotNull null
            val url = format.url?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            itag to url
        }.distinctBy { (itag, _) -> itag }
}

private data class YtDlpResult(
    val finished: Boolean,
    val exitCode: Int,
    val output: String,
)

private fun runYtDlp(command: List<String>): YtDlpResult {
    val process =
        ProcessBuilder(command)
            .redirectErrorStream(true)
            .start()
    val output = StringBuilder()
    val reader =
        thread(start = true, isDaemon = true, name = "simpmusic-ytdlp-output") {
            process.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { line -> output.appendLine(line) }
            }
        }

    val finished = process.waitFor(YTDLP_TIMEOUT_SECONDS, TimeUnit.SECONDS)
    if (!finished) {
        process.destroyForcibly()
    }
    reader.join(1_000)

    return YtDlpResult(
        finished = finished,
        exitCode = if (finished) process.exitValue() else -1,
        output = output.toString(),
    )
}

private fun String.extractJsonObject(): String? {
    val start = indexOf('{')
    val end = lastIndexOf('}')
    if (start < 0 || end <= start) return null
    return substring(start, end + 1)
}

private fun String.toCookieField(): String =
    replace('\t', ' ')
        .replace('\r', ' ')
        .replace('\n', ' ')

private fun String.toSafeYtDlpMessage(): String =
    lineSequence()
        .map { line ->
            line
                .replace(Regex("""https?://\S+"""), "<url>")
                .replace(Regex("""--cookies\s+\S+"""), "--cookies <file>")
        }.filter { it.isNotBlank() }
        .toList()
        .takeLast(3)
        .joinToString(" | ")
        .ifBlank { "no output" }
