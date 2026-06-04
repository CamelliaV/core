package com.simpmusic.media_jvm

import com.maxrave.logger.Logger
import uk.co.caprica.vlcj.binding.lib.LibC
import uk.co.caprica.vlcj.factory.discovery.strategy.NativeDiscoveryStrategy
import java.io.File

/**
 * Custom NativeDiscoveryStrategy for Windows and Linux.
 * Discovers bundled VLC native libraries from compose.application.resources.dir.
 *
 * Adapted from https://github.com/mahozad/cutcon DefaultVlcDiscoverer
 */
class DefaultVlcDiscoverer : NativeDiscoveryStrategy {

    private val tag = "DefaultVlcDiscoverer"

    override fun supported(): Boolean {
        val os = System.getProperty("os.name", "").lowercase()
        // Supported on everything except macOS (handled by MacOsVlcDiscoverer)
        return !os.contains("mac")
    }

    override fun discover(): String? {
        return findBundledVlcPath()
    }

    override fun onFound(path: String): Boolean {
        Logger.i(tag, "Found native VLC libraries in $path")
        return true
    }

    override fun onSetPluginPath(path: String): Boolean {
        // vlcj's NativeDiscovery.tryPluginPath() only invokes this callback
        // when the VLC_PLUGIN_PATH env var is null/empty, and it delegates
        // the actual setenv call to the strategy itself (verified by
        // decompiling vlcj-4.12.1's NativeDiscovery bytecode). The built-in
        // strategies extend BaseNativeDiscoveryStrategy which performs the
        // setenv internally, but since we implement the interface directly,
        // we have to do it ourselves — otherwise libvlc_new() returns NULL
        // with the bundled VLC because libvlc cannot locate the plugins
        // subdirectory next to libvlc.so.
        return try {
            val ok = LibC.INSTANCE.setenv("VLC_PLUGIN_PATH", path, 1) == 0
            Logger.i(tag, "VLC plugin path set to $path (setenv ok=$ok)")
            ok
        } catch (t: Throwable) {
            Logger.e(tag, "Failed to set VLC_PLUGIN_PATH env var to $path: $t")
            false
        }
    }

    companion object {
        private const val TAG = "DefaultVlcDiscoverer"

        /**
         * Find bundled VLC native libraries path.
         * Search order:
         * 1. vlc.bundled.path system property (dev mode or local wrapper)
         * 2. compose.application.resources.dir and its packaged app siblings
         * 3. Relative vlc-natives/<os> fallback
         */
        fun findBundledVlcPath(): String? {
            // 1. Explicit path set by Gradle run tasks or a local launcher.
            System.getProperty("vlc.bundled.path")?.let { bundledPath ->
                existingVlcDir(File(bundledPath))?.let { dir ->
                    Logger.i(TAG, "Found VLC via vlc.bundled.path: ${dir.absolutePath}")
                    return dir.absolutePath
                }
            }

            // 2. Packaged app: jpackage points resources at lib/app/resources,
            // while the bundled VLC payload is usually a sibling at lib/app/vlc.
            System.getProperty("compose.application.resources.dir")?.let { resourcesPath ->
                val resourcesDir = File(resourcesPath)
                listOfNotNull(
                    resourcesDir,
                    resourcesDir.resolve("vlc"),
                    resourcesDir.parentFile?.resolve("vlc"),
                ).distinctBy { it.absolutePath }.forEach { dir ->
                    findVlcInDirectory(dir)?.let { return it }
                }
            }

            // 3. Fallback: relative to working directory.
            val osName = System.getProperty("os.name", "").lowercase()
            val subDirs = when {
                osName.contains("win") -> listOf("windows", "windows-x64", "windows-arm64")
                osName.contains("mac") -> listOf("macos", "macos-x64", "macos-arm64")
                else -> listOf("linux", "linux-x64", "linux-aarch64")
            }
            subDirs.forEach { subDir ->
                existingVlcDir(File("vlc-natives/$subDir"))?.let { return it.absolutePath }
            }

            return null
        }

        private fun existingVlcDir(dir: File): File? =
            dir
                .takeIf { it.exists() && it.isDirectory && hasVlcLib(it) }
                ?.absoluteFile

        private fun findVlcInDirectory(dir: File): String? {
            if (!dir.exists() || !dir.isDirectory) return null
            if (hasVlcLib(dir)) return dir.absolutePath
            // Check subdirectories (vlc-setup may organize by OS)
            dir.listFiles()?.filter { it.isDirectory }?.forEach { subDir ->
                if (hasVlcLib(subDir)) return subDir.absolutePath
            }
            return null
        }

        private fun hasVlcLib(dir: File): Boolean =
            dir.listFiles()?.any {
                it.name.startsWith("libvlc") || it.name == "vlc.dll"
            } == true
    }
}
