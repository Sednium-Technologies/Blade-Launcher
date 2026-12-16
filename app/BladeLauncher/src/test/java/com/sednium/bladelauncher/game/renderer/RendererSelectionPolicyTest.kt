package com.sednium.bladelauncher.game.renderer

import com.sednium.bladelauncher.game.renderer.renderers.AutoRenderer
import com.sednium.bladelauncher.game.renderer.renderers.GL4ESRenderer
import com.sednium.bladelauncher.game.renderer.renderers.NGGL4ESRenderer
import com.sednium.bladelauncher.game.renderer.renderers.VulkanZinkRenderer
import com.sednium.bladelauncher.utils.device.GpuFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RendererSelectionPolicyTest {
    private val all = listOf(AutoRenderer, NGGL4ESRenderer, GL4ESRenderer, VulkanZinkRenderer)

    @Test
    fun maliPrefersAvailableGles3RendererEvenWhenVulkanExists() {
        assertEquals(
            NGGL4ESRenderer,
            RendererSelectionPolicy.select(all, GpuFamily.ARM_MALI, hasVulkan = true)
        )
    }

    @Test
    fun maliFallsBackToGles2WhenGles3IsUnavailable() {
        assertEquals(
            GL4ESRenderer,
            RendererSelectionPolicy.select(listOf(AutoRenderer, GL4ESRenderer), GpuFamily.ARM_MALI, true)
        )
    }

    @Test
    fun adrenoUsesZinkOnlyWhenVulkanIsAvailable() {
        assertEquals(
            VulkanZinkRenderer,
            RendererSelectionPolicy.select(all, GpuFamily.QUALCOMM_ADRENO, hasVulkan = true)
        )
        assertEquals(
            NGGL4ESRenderer,
            RendererSelectionPolicy.select(all, GpuFamily.QUALCOMM_ADRENO, hasVulkan = false)
        )
    }

    @Test
    fun unknownGpuNeverAssumesVulkanIsBest() {
        assertEquals(
            NGGL4ESRenderer,
            RendererSelectionPolicy.select(all, GpuFamily.UNKNOWN, hasVulkan = true)
        )
    }

    @Test
    fun doesNotReturnUnavailableRendererSingleton() {
        val only = listOf(AutoRenderer, GL4ESRenderer)
        assertEquals(GL4ESRenderer, RendererSelectionPolicy.select(only, GpuFamily.ARM_MALI, true))
    }

    @Test
    fun emptyCandidateListReturnsNull() {
        assertNull(RendererSelectionPolicy.select(emptyList(), GpuFamily.ARM_MALI, false))
    }

    @Test
    fun autoPlaceholderIsNeverReturnedAsConcreteRenderer() {
        assertNull(RendererSelectionPolicy.select(listOf(AutoRenderer), GpuFamily.ARM_MALI, false))
    }

    @Test
    fun modernRenderingPipelineAvoidsGles2WhenModernRendererExists() {
        val selected = RendererSelectionPolicy.select(
            candidates = listOf(AutoRenderer, GL4ESRenderer, NGGL4ESRenderer),
            gpuFamily = GpuFamily.ARM_MALI,
            hasVulkan = false,
            workload = RendererWorkload(sodium = true)
        )
        assertEquals(NGGL4ESRenderer, selected)
    }

    @Test
    fun previouslyFailedRendererIsSkippedWhenAlternativeExists() {
        val selected = RendererSelectionPolicy.select(
            candidates = listOf(AutoRenderer, NGGL4ESRenderer, GL4ESRenderer),
            gpuFamily = GpuFamily.ARM_MALI,
            hasVulkan = false,
            failedRendererIds = setOf(NGGL4ESRenderer.getUniqueIdentifier())
        )
        assertEquals(GL4ESRenderer, selected)
    }
}
