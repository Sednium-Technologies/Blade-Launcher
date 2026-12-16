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

import com.sednium.bladelauncher.utils.device.DeviceHardwareProfiler
import com.sednium.bladelauncher.utils.logging.Logger
import java.io.File

/**
 * Applies only safe defaults to a newly-created Minecraft options file.
 *
 * Existing graphics options belong to the player. In particular, this class must
 * never silently enable expensive effects or overwrite settings on every launch.
 */
object GameGraphicsAutoTuner {
    private const val TAG = "GraphicsAutoTuner"

    fun tuneSettings(gameDir: File) {
        runCatching {
            val optionsFile = File(gameDir, "options.txt")
            if (optionsFile.exists()) {
                val content = optionsFile.readText()
                val lines = content.lineSequence().toList()

                // Preserve every existing user option. Add a conservative render
                // distance only when Minecraft has not written one yet.
                if (lines.none { it.startsWith("renderDistance:") }) {
                    val optimalChunk = DeviceHardwareProfiler.getOptimalChunkDistance()
                    val separator = if (content.isEmpty() || content.endsWith("\n")) "" else "\n"
                    optionsFile.writeText(content + separator + "renderDistance:$optimalChunk\n")
                    Logger.info(TAG, "Added default renderDistance: $optimalChunk for GPU: ${DeviceHardwareProfiler.getGpuFamily()}")
                } else {
                    Logger.info(TAG, "Preserving existing Minecraft graphics options")
                }
            } else {
                val optimalChunk = DeviceHardwareProfiler.getOptimalChunkDistance()
                optionsFile.parentFile?.mkdirs()
                optionsFile.writeText("renderDistance:$optimalChunk\n")
                Logger.info(TAG, "Created options.txt with conservative renderDistance: $optimalChunk")
            }
        }.onFailure {
            Logger.warning(TAG, "Graphics defaults skipped: ${it.message}")
        }
    }
}
