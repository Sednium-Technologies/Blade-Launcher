package com.sednium.bladelauncher.game.renderer

import com.sednium.bladelauncher.game.addons.modloader.ModLoader
import com.sednium.bladelauncher.game.version.mod.LocalMod
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RendererWorkloadTest {
    private fun mod(id: String, enabled: Boolean = true) = LocalMod(
        modFile = File(if (enabled) "test-$id.jar" else "test-$id.jar.disabled"),
        fileSize = 1L,
        id = id,
        loader = ModLoader.FABRIC,
        name = id,
        authors = emptyList()
    )

    @Test
    fun detectsSodiumAndIris() {
        val workload = RendererWorkload.fromMods(listOf(mod("sodium"), mod("iris")))
        assertTrue(workload.sodium)
        assertTrue(workload.iris)
        assertTrue(workload.modernRenderingPipeline)
    }

    @Test
    fun ignoresDisabledModsAndNonModFiles() {
        val workload = RendererWorkload.fromMods(listOf(mod("sodium", enabled = false)))
        assertFalse(workload.sodium)
        assertFalse(workload.modernRenderingPipeline)
    }

    @Test
    fun detectsRenderPearlIdVariants() {
        assertTrue(RendererWorkload.fromMods(listOf(mod("render_pearl"))).renderPearl)
    }
}
