/*
 * Blade Launcher
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.sednium.bladelauncher.game.renderer.renderers

import android.content.Context
import com.sednium.bladelauncher.game.renderer.RendererInterface
import com.sednium.bladelauncher.utils.device.DeviceHardwareProfiler

object AutoRenderer : RendererInterface {
    override fun getRendererId(): String = "auto"

    override fun getUniqueIdentifier(): String = "auto"

    override fun getRendererName(): String = "Auto (Recommended)"

    override fun getRendererSummary(): String =
        "Automatically picks the best renderer and chunk distance for your GPU."

    fun getResolvedSummary(context: Context): String {
        val resolved = DeviceHardwareProfiler.resolveRenderer(context, "auto")
        val gpuLabel = DeviceHardwareProfiler.getGpuDisplayLabel()
        val chunks = DeviceHardwareProfiler.getOptimalChunkDistance()
        return "Auto \u2192 ${resolved.getRendererName()} \u00B7 $gpuLabel \u00B7 $chunks chunks"
    }

    override fun getRendererEnv(): Lazy<Map<String, String>> = lazy { emptyMap() }

    override fun getDlopenLibrary(): Lazy<List<String>> = lazy { emptyList() }

    override fun getRendererLibrary(): String = ""
}
