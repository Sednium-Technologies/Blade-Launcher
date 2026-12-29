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
import java.util.Locale

object AutoRenderer : RendererInterface {
    override fun getRendererId(): String = "auto"

    override fun getUniqueIdentifier(): String = "auto"

    override fun getRendererName(): String = "Auto (Recommended)"

    override fun getRendererSummary(): String =
        "Automatically picks the best renderer and chunk distance for your GPU."

    @JvmOverloads
    fun getResolvedSummary(context: Context, minecraftVersion: String? = null): String {
        val profile = DeviceHardwareProfiler.captureDeviceProfile(context)
        val resolved = DeviceHardwareProfiler.resolveRenderer(context, "auto", minecraftVersion)
        val chunks = DeviceHardwareProfiler.getOptimalChunkDistance()
        return formatResolvedSummary(resolved.getRendererName(), profile, chunks)
    }

    internal fun formatResolvedSummary(
        resolvedRendererName: String,
        profile: com.sednium.bladelauncher.utils.device.DeviceProfile,
        optimalChunks: Int
    ): String {
        val glesLabel = "GLES %.1f".format(Locale.US, profile.glesVersion)
        val vkLabel = if (profile.vulkanVersion > 0.0) {
            "VK %.1f".format(Locale.US, profile.vulkanVersion)
        } else {
            "No VK"
        }
        return "Auto \u2192 $resolvedRendererName \u00B7 ${profile.gpuRendererName} \u00B7 $glesLabel \u00B7 $vkLabel \u00B7 $optimalChunks chunks"
    }

    override fun getRendererEnv(): Lazy<Map<String, String>> = lazy { emptyMap() }

    override fun getDlopenLibrary(): Lazy<List<String>> = lazy { emptyList() }

    override fun getRendererLibrary(): String = ""
}
