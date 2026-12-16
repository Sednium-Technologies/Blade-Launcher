/*
 * Blade Launcher
 * Copyright (C) 2026 Sednium Technologies
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.sednium.bladelauncher.game.renderer

import com.sednium.bladelauncher.utils.device.GpuFamily

/**
 * Pure renderer-selection policy. It only chooses from the supplied candidates;
 * it never invents a renderer that is unavailable on the current device.
 */
internal object RendererSelectionPolicy {
    fun select(
        candidates: List<RendererInterface>,
        gpuFamily: GpuFamily,
        hasVulkan: Boolean
    ): RendererInterface? {
        if (candidates.isEmpty()) return null

        val usable = candidates.filterNot {
            it.getRendererId().equals("auto", ignoreCase = true) ||
                it.getUniqueIdentifier().equals("auto", ignoreCase = true)
        }.ifEmpty { candidates }

        fun findRendererId(id: String) =
            usable.firstOrNull { it.getRendererId().equals(id, ignoreCase = true) }

        return when (gpuFamily) {
            GpuFamily.QUALCOMM_ADRENO ->
                if (hasVulkan) findRendererId("vulkan_zink") ?: usable.first()
                else findRendererId("opengles3") ?: usable.first()

            // Mali and PowerVR stay on the GLES path by default. Vulkan support
            // alone is not evidence that Zink is performant or stable on them.
            GpuFamily.ARM_MALI, GpuFamily.POWERVR, GpuFamily.INTEL_MESA ->
                findRendererId("opengles3")
                    ?: findRendererId("opengles2")
                    ?: usable.first()

            GpuFamily.UNKNOWN -> usable.first()
        }
    }
}
