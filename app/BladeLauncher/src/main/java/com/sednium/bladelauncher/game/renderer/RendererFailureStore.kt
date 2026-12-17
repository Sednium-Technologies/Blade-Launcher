package com.sednium.bladelauncher.game.renderer

import java.io.File
import java.util.Properties

/**
 * Stores confirmed renderer native-library load failures per game directory
 * and Minecraft version. Ordinary game crashes are never attributed to GL.
 */
object RendererFailureStore {
    private const val DIRECTORY = ".blade"
    private const val FILE_NAME = "renderer-failures.properties"
    private const val FAILURE_TTL_MS = 7L * 24L * 60L * 60L * 1000L

    private fun file(gameDir: File): File = File(File(gameDir, DIRECTORY), FILE_NAME)

    @Synchronized
    fun failedRendererIds(gameDir: File, minecraftVersion: String): Set<String> {
        val properties = load(gameDir)
        val prefix = "${minecraftVersion}|"
        val now = System.currentTimeMillis()
        return properties.stringPropertyNames()
            .filter { it.startsWith(prefix) }
            .mapNotNull { key ->
                val rendererId = key.removePrefix(prefix)
                val recordedAt = properties.getProperty(key)
                    ?.substringBefore('|')
                    ?.toLongOrNull()
                rendererId.takeIf {
                    it.isNotBlank() && recordedAt != null &&
                        now - recordedAt in 0..FAILURE_TTL_MS
                }
            }
            .toSet()
    }

    @Synchronized
    fun recordFailure(gameDir: File, minecraftVersion: String, rendererId: String, reason: String) {
        if (minecraftVersion.isBlank() || rendererId.isBlank()) return
        val target = file(gameDir)
        val properties = load(gameDir)
        properties.setProperty(
            "${minecraftVersion}|${rendererId}",
            "${System.currentTimeMillis()}|${reason.take(240)}"
        )
        persist(target, properties)
    }

    @Synchronized
    fun clearRendererFailure(gameDir: File, minecraftVersion: String, rendererId: String) {
        if (minecraftVersion.isBlank() || rendererId.isBlank()) return
        val target = file(gameDir)
        if (!target.isFile) return
        val properties = load(gameDir)
        properties.remove("${minecraftVersion}|${rendererId}")
        if (properties.isEmpty()) {
            runCatching { target.delete() }
        } else {
            persist(target, properties)
        }
    }

    @Synchronized
    fun clear(gameDir: File, minecraftVersion: String? = null) {
        val target = file(gameDir)
        if (!target.isFile) return
        if (minecraftVersion == null) {
            runCatching { target.delete() }
            return
        }
        val properties = load(gameDir)
        val prefix = "${minecraftVersion}|"
        properties.stringPropertyNames()
            .filter { it.startsWith(prefix) }
            .forEach { key -> properties.remove(key) }
        if (properties.isEmpty()) {
            runCatching { target.delete() }
        } else {
            persist(target, properties)
        }
    }

    /**
     * Failure history is diagnostic state and must never interrupt a game launch.
     * Storage errors therefore leave the launcher usable and simply skip persistence.
     */
    private fun persist(target: File, properties: Properties) {
        runCatching {
            val parent = target.parentFile ?: return@runCatching
            if (!parent.exists() && !parent.mkdirs() && !parent.isDirectory) {
                return@runCatching
            }

            // Write a complete snapshot before replacing the live file. A process
            // interruption during Properties.store must not truncate the previous
            // renderer history and make every recorded failure disappear.
            val temporary = File(parent, "${target.name}.tmp")
            try {
                temporary.outputStream().use { output ->
                    properties.store(output, "Blade Launcher confirmed renderer load failures")
                    output.fd.sync()
                }

                if (!temporary.renameTo(target)) {
                    // Some filesystems do not replace an existing destination via
                    // renameTo. Keep the diagnostic store best-effort on those
                    // filesystems rather than allowing storage to block launch.
                    target.outputStream().use { output ->
                        properties.store(output, "Blade Launcher confirmed renderer load failures")
                        output.flush()
                    }
                }
            } finally {
                if (temporary.exists()) temporary.delete()
            }
        }
    }

    private fun load(gameDir: File): Properties = Properties().apply {
        val source = file(gameDir)
        if (source.isFile) runCatching { source.inputStream().use { load(it) } }
    }
}
