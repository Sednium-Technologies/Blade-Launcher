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

                if (content.contains("ao:false")) {
                    content = content.replace("ao:false", "ao:true")
                    modified = true
                }
                if (content.contains("cutoutLeaves:false")) {
                    content = content.replace("cutoutLeaves:false", "cutoutLeaves:true")
                    modified = true
                }
                // Critical stability fix for mobile GPUs / GLES3 translation layers:
                // Mipmaps > 0 cause texture atlas generation failures and black screens after the Mojang splash on mobile GPUs.
                // Ensure mipmaps are disabled (0) and fullscreen is false to guarantee stable rendering.
                if (content.contains("mipmapLevels:4") || content.contains("mipmapLevels:3") || content.contains("mipmapLevels:2") || content.contains("mipmapLevels:1")) {
                    content = content.replace(Regex("mipmapLevels:[1-4]"), "mipmapLevels:0")
                    modified = true
                }
                if (content.contains("fullscreen:true")) {
                    content = content.replace("fullscreen:true", "fullscreen:false")
                    modified = true
                }
                if (disableImprovedTransparency) {
                    if (content.contains("improvedTransparency:true")) {
                        content = content.replace("improvedTransparency:true", "improvedTransparency:false")
                        modified = true
                    } else if (!content.contains("improvedTransparency:")) {
                        content = appendOption(content, "improvedTransparency:false")
                        modified = true
                    }
                }
                if (isPowerVr) {
                    if (Regex("graphicsMode:[12]").containsMatchIn(content)) {
                        content = content.replace(Regex("graphicsMode:[12]"), "graphicsMode:0")
                        modified = true
                    } else if (!content.contains("graphicsMode:")) {
                        content = appendOption(content, "graphicsMode:0")
                        modified = true
                    }
                    if (!content.contains("mipmapLevels:")) {
                        content = appendOption(content, "mipmapLevels:0")
                        modified = true
                    }
                    if (!content.contains("fullscreen:")) {
                        content = appendOption(content, "fullscreen:false")
                        modified = true
                    }
                }
                if (content.contains("graphicsPreset:\"custom\"") || content.contains("graphicsPreset:\"fast\"")) {
                    content = content.replace("graphicsPreset:\"custom\"", "graphicsPreset:\"fancy\"")
                        .replace("graphicsPreset:\"fast\"", "graphicsPreset:\"fancy\"")
                    modified = true
                }
                if (content.contains("renderClouds:\"false\"")) {
                    content = content.replace("renderClouds:\"false\"", "renderClouds:\"true\"")
                    modified = true
                } else if (content.contains("renderClouds:false")) {
                    content = content.replace("renderClouds:false", "renderClouds:true")
                    modified = true
                }

                if (forcePreferOpenGl) {
                    val prefRegex = Regex("""^graphicsApiPreference:[^\r\n]*""", RegexOption.MULTILINE)
                    val legacyRegex = Regex("""^graphicsApi:[^\r\n]*""", RegexOption.MULTILINE)
                    when {
                        prefRegex.containsMatchIn(content) -> {
                            val updated = prefRegex.replace(content, "graphicsApiPreference:prefer_opengl")
                            if (updated != content) {
                                content = updated
                                modified = true
                            }
                        }
                        legacyRegex.containsMatchIn(content) -> {
                            val updated = legacyRegex.replace(content, "graphicsApi:prefer_opengl")
                            if (updated != content) {
                                content = updated
                                modified = true
                            }
                        }
                        else -> {
                            content = appendOption(content, "graphicsApiPreference:prefer_opengl")
                            modified = true
                        }
                    }
                }

                // If renderDistance is not specified, auto-tune based on hardware profiler.
                // If it is already present, preserve the user's manual choice.
                if (!content.contains("renderDistance:")) {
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
