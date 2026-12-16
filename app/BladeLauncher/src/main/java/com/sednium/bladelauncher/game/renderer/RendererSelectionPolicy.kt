/*
 * Blade Launcher
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.sednium.bladelauncher.game.renderer

import com.sednium.bladelauncher.utils.device.GpuFamily

/** Pure renderer-selection policy. Only supplied device-compatible candidates are eligible. */
internal object RendererSelectionPolicy {
    fun select(
        candidates: List<RendererInterface>,
        gpuFamily: GpuFamily,
        hasVulkan: Boolean,
        workload: RendererWorkload = RendererWorkload(),
        failedRendererIds: Set<String> = emptySet()
    ): RendererInterface? {
        if (candidates.isEmpty()) return null

        val usable = candidates.filterNot {
            it.getRendererId().equals("auto", ignoreCase = true) ||
                it.getUniqueIdentifier().equals("auto", ignoreCase = true)
        }
        if (usable.isEmpty()) return null

        val healthy = usable.filterNot { renderer ->
            renderer.getUniqueIdentifier() in failedRendererIds ||
                renderer.getRendererId() in failedRendererIds
        }
        // If every available renderer has a recent confirmed load failure,
        // fail clearly instead of cycling back into the same broken choice.
        if (healthy.isEmpty()) return null

        // Sodium/Iris-era pipelines require a modern GL path. Do not choose
        // the GLES2 compatibility renderer when a GLES3+ alternative exists.
        val pipelineCompatible = if (workload.modernRenderingPipeline) {
            healthy.filterNot { it.getRendererId().equals("opengles2", ignoreCase = true) }
                .ifEmpty { healthy }
        } else healthy

        fun findRendererId(id: String) =
            pipelineCompatible.firstOrNull { it.getRendererId().equals(id, ignoreCase = true) }

        return when (gpuFamily) {
            GpuFamily.QUALCOMM_ADRENO ->
                if (hasVulkan) findRendererId("vulkan_zink") ?: pipelineCompatible.first()
                else findRendererId("opengles3") ?: pipelineCompatible.first()

            GpuFamily.ARM_MALI, GpuFamily.POWERVR, GpuFamily.INTEL_MESA ->
                findRendererId("opengles3")
                    ?: findRendererId("opengles2")
                    ?: pipelineCompatible.first()

            GpuFamily.UNKNOWN -> pipelineCompatible.first()
        }
    }
}
