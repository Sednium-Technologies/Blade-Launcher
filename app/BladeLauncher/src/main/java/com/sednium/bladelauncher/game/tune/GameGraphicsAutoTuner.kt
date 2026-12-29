/*
 * Zalith Launcher 2
 * Copyright (C) 2025 MovTery <movtery228@qq.com> and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/gpl-3.0.txt>.
 */

package com.sednium.bladelauncher.game.tune

import com.sednium.bladelauncher.game.renderer.Renderers
import com.sednium.bladelauncher.game.renderer.renderers.MobileGluesRenderer
import com.sednium.bladelauncher.utils.device.DeviceHardwareProfiler
import com.sednium.bladelauncher.utils.device.GpuFamily
import com.sednium.bladelauncher.utils.logging.Logger
import java.io.File

object GameGraphicsAutoTuner {
    private const val TAG = "GraphicsAutoTuner"

    @JvmOverloads
    fun tuneSettings(
        gameDir: File,
        minecraftVersion: String? = null,
        rendererId: String? = null
    ) {
        runCatching {
            val optionsFile = File(gameDir, "options.txt")
            val effectiveRendererId = rendererId ?: if (Renderers.isCurrentRendererValid()) {
                Renderers.getCurrentRenderer().getRendererId()
            } else {
                null
            }
            val gpuFamily = DeviceHardwareProfiler.getGpuFamily()
            val isPowerVr = gpuFamily == GpuFamily.POWERVR
            val isMali = gpuFamily == GpuFamily.ARM_MALI
            val isMobileGlues = effectiveRendererId == MobileGluesRenderer.getRendererId() ||
                (Renderers.isCurrentRendererValid() && Renderers.getCurrentRenderer() is MobileGluesRenderer)
            // 26.3 OIT shaders fail on Mali/PowerVR GLES compilers (e.g. S0015 indexed output arrays).
            val disableImprovedTransparency = isPowerVr || isMali || isMobileGlues
            // 26.4+ defaults to Vulkan/SPIR-V unless graphicsApiPreference is set to prefer_opengl.
            val forcePreferOpenGl = isMinecraft26_4OrNewer(minecraftVersion) &&
                isOpenGlTranslationRenderer(effectiveRendererId)
            if (optionsFile.exists()) {
                var content = optionsFile.readText()
                var modified = false

                fun replaceLineMatch(pattern: Regex, replacement: String) {
                    val updated = pattern.replace(content, replacement)
                    if (updated != content) {
                        content = updated
                        modified = true
                    }
                }

                replaceLineMatch(Regex("""^ao:false(?=\r?$)""", RegexOption.MULTILINE), "ao:true")
                replaceLineMatch(Regex("""^cutoutLeaves:false(?=\r?$)""", RegexOption.MULTILINE), "cutoutLeaves:true")
                // Critical stability fix for mobile GPUs / GLES3 translation layers:
                // Mipmaps > 0 cause texture atlas generation failures and black screens after the Mojang splash on mobile GPUs.
                // Ensure mipmaps are disabled (0) and fullscreen is false to guarantee stable rendering.
                replaceLineMatch(Regex("""^mipmapLevels:[1-4](?=\r?$)""", RegexOption.MULTILINE), "mipmapLevels:0")
                replaceLineMatch(Regex("""^fullscreen:true(?=\r?$)""", RegexOption.MULTILINE), "fullscreen:false")

                val improvedTransparencyKey = Regex("""^improvedTransparency:""", RegexOption.MULTILINE)
                if (disableImprovedTransparency) {
                    if (Regex("""^improvedTransparency:true(?=\r?$)""", RegexOption.MULTILINE).containsMatchIn(content)) {
                        replaceLineMatch(Regex("""^improvedTransparency:true(?=\r?$)""", RegexOption.MULTILINE), "improvedTransparency:false")
                    } else if (!improvedTransparencyKey.containsMatchIn(content)) {
                        content = appendOption(content, "improvedTransparency:false")
                        modified = true
                    }
                }
                if (isPowerVr) {
                    val graphicsModeKey = Regex("""^graphicsMode:""", RegexOption.MULTILINE)
                    if (Regex("""^graphicsMode:[12](?=\r?$)""", RegexOption.MULTILINE).containsMatchIn(content)) {
                        replaceLineMatch(Regex("""^graphicsMode:[12](?=\r?$)""", RegexOption.MULTILINE), "graphicsMode:0")
                    } else if (!graphicsModeKey.containsMatchIn(content)) {
                        content = appendOption(content, "graphicsMode:0")
                        modified = true
                    }
                    if (!Regex("""^mipmapLevels:""", RegexOption.MULTILINE).containsMatchIn(content)) {
                        content = appendOption(content, "mipmapLevels:0")
                        modified = true
                    }
                    if (!Regex("""^fullscreen:""", RegexOption.MULTILINE).containsMatchIn(content)) {
                        content = appendOption(content, "fullscreen:false")
                        modified = true
                    }
                }
                replaceLineMatch(Regex("""^graphicsPreset:"(?:custom|fast)"(?=\r?$)""", RegexOption.MULTILINE), "graphicsPreset:\"fancy\"")
                replaceLineMatch(Regex("""^renderClouds:"false"(?=\r?$)""", RegexOption.MULTILINE), "renderClouds:\"true\"")
                replaceLineMatch(Regex("""^renderClouds:false(?=\r?$)""", RegexOption.MULTILINE), "renderClouds:true")

                if (forcePreferOpenGl) {
                    val prefRegex = Regex("""^graphicsApiPreference:[^\r\n]*""", RegexOption.MULTILINE)
                    val legacyRegex = Regex("""^graphicsApi:[^\r\n]*""", RegexOption.MULTILINE)
                    when {
                        prefRegex.containsMatchIn(content) -> {
                            replaceLineMatch(prefRegex, "graphicsApiPreference:prefer_opengl")
                        }
                        legacyRegex.containsMatchIn(content) -> {
                            replaceLineMatch(legacyRegex, "graphicsApi:prefer_opengl")
                        }
                        else -> {
                            content = appendOption(content, "graphicsApiPreference:prefer_opengl")
                            modified = true
                        }
                    }
                }

                // If renderDistance is not specified, auto-tune based on hardware profiler.
                // If it is already present, preserve the user's manual choice.
                if (!Regex("""^renderDistance:""", RegexOption.MULTILINE).containsMatchIn(content)) {
                    val optimalChunk = DeviceHardwareProfiler.getOptimalChunkDistance()
                    content = appendOption(content, "renderDistance:$optimalChunk")
                    modified = true
                    Logger.info(TAG, "Auto-tuned renderDistance: $optimalChunk for GPU: ${DeviceHardwareProfiler.getGpuFamily()}")
                } else {
                    Logger.info(TAG, "Preserving existing user renderDistance setting in options.txt")
                }

                if (modified) {
                    optionsFile.writeText(content)
                    Logger.info(TAG, "Auto-tuned options.txt for optimal block and sky graphics")
                }
            } else {
                // Fresh install: initialize options.txt with optimal chunk distance and safe mobile settings
                val optimalChunk = DeviceHardwareProfiler.getOptimalChunkDistance()
                optionsFile.parentFile?.mkdirs()
                val baseOptions = buildString {
                    appendLine("renderDistance:$optimalChunk")
                    appendLine("mipmapLevels:0")
                    appendLine("fullscreen:false")
                    if (disableImprovedTransparency) {
                        appendLine("improvedTransparency:false")
                    }
                    if (isPowerVr) {
                        appendLine("graphicsMode:0")
                    }
                    if (forcePreferOpenGl) {
                        appendLine("graphicsApiPreference:prefer_opengl")
                    }
                }
                optionsFile.writeText(baseOptions)
                Logger.info(TAG, "Created options.txt with initial optimal renderDistance and safe mobile settings")
            }

            val skyboxifyFile = File(gameDir, "config/skyboxify.json")
            if (skyboxifyFile.exists()) {
                var content = skyboxifyFile.readText()
                if (content.contains("\"renderStars\": false") || content.contains("\"renderStars\":false")) {
                    content = content.replace("\"renderStars\": false", "\"renderStars\": true")
                        .replace("\"renderStars\":false", "\"renderStars\": true")
                    skyboxifyFile.writeText(content)
                    Logger.info(TAG, "Enabled stars in skyboxify.json")
                }
            }
        }.onFailure {
            Logger.warning(TAG, "Auto-tuning skipped: ${it.message}")
        }
    }

    internal fun isMinecraft26_4OrNewer(minecraftVersion: String?): Boolean {
        val raw = minecraftVersion?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        val match = Regex("""^(\d+)\.(\d+)(?:\.(\d+))?""").find(raw) ?: return false
        val major = match.groupValues[1].toIntOrNull() ?: return false
        val minor = match.groupValues[2].toIntOrNull() ?: return false
        return major > 26 || (major == 26 && minor >= 4)
    }

    internal fun isOpenGlTranslationRenderer(rendererId: String?): Boolean {
        val id = rendererId?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return false
        return id.startsWith("opengles") ||
            id.contains("gl4es") ||
            id.contains("ltw") ||
            id.contains("mobileglues")
    }

    private fun appendOption(content: String, line: String): String {
        return when {
            content.isEmpty() -> "$line\n"
            content.endsWith("\n") -> "$content$line\n"
            else -> "$content\n$line\n"
        }
    }
}
